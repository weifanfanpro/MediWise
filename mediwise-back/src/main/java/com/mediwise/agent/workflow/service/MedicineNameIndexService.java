package com.mediwise.agent.workflow.service;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.common.constant.AppConstants;
import com.mediwise.entity.MedicineLibrary;
import com.mediwise.entity.MedicineNameIndex;
import com.mediwise.mapper.MedicineLibraryMapper;
import com.mediwise.mapper.MedicineNameIndexMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.sourceforge.pinyin4j.PinyinHelper;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 药品名结构化索引：商品名、通用名、去剂型变体，生成归一化名称 + n-gram token + 拼音，支持模糊召回。
 *
 * @author mediwise
 * @date 2026/12/18
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MedicineNameIndexService {

    private static final String[] DOSAGE_WORDS = {
            "颗粒", "胶囊", "口服液", "注射液", "片剂", "糖浆", "软膏", "乳膏", "滴眼液",
            "喷雾剂", "凝胶", "冲剂", "合剂", "溶液", "缓释片", "分散片", "咀嚼片", "片", "丸", "散", "贴", "栓"
    };

    private final MedicineNameIndexMapper indexMapper;
    private final MedicineLibraryMapper libraryMapper;

    /** 启动时重建索引（先尝试创建表由 SQL 完成；表缺失时忽略）。 */
    @EventListener(ApplicationReadyEvent.class)
    public void rebuildOnStartup() {
        try {
            rebuildAll();
        } catch (Exception e) {
            log.warn("药品名索引重建跳过（请确认已执行 phase0_workflow_upgrade.sql）: {}", e.getMessage());
        }
    }

    public synchronized int rebuildAll() {
        indexMapper.delete(null);
        List<MedicineLibrary> libraries = libraryMapper.selectList(new LambdaQueryWrapper<MedicineLibrary>()
                .eq(MedicineLibrary::getStatus, AppConstants.LIB_STATUS_IN_KB));
        int count = 0;
        for (MedicineLibrary lib : libraries) {
            Set<String> names = new LinkedHashSet<>();
            if (StringUtils.hasText(lib.getTradeName())) {
                names.add(lib.getTradeName().trim());
            }
            if (StringUtils.hasText(lib.getGenericName())) {
                names.add(lib.getGenericName().trim());
            }
            for (String name : new ArrayList<>(names)) {
                String variant = stripDosage(name);
                if (StringUtils.hasText(variant) && !variant.equals(name)) {
                    names.add(variant);
                }
            }
            int i = 0;
            for (String name : names) {
                MedicineNameIndex row = new MedicineNameIndex();
                row.setLibraryId(lib.getId());
                row.setName(name);
                row.setNameType(i == 0 && name.equals(lib.getTradeName()) ? "trade"
                        : name.equals(lib.getGenericName()) ? "generic" : "variant");
                row.setNormalizedName(normalize(name));
                row.setTokens(String.join(" ", ngrams(normalize(name))));
                String py = pinyin(name);
                row.setPinyin(py);
                row.setPinyinInitials(initials(name));
                row.setUpdatedAt(LocalDateTime.now());
                indexMapper.insert(row);
                count++;
                i++;
            }
        }
        log.info("药品名索引重建完成: libraries={}, rows={}", libraries.size(), count);
        return count;
    }

    /**
     * 模糊检索候选药品库记录（按得分降序）。
     */
    public List<MedicineLibrary> search(String rawQuery, int limit) {
        if (!StringUtils.hasText(rawQuery)) {
            return List.of();
        }
        String q = normalize(rawQuery);
        if (q.length() < 2) {
            return List.of();
        }
        Set<String> qTokens = ngrams(q);
        boolean asciiQuery = q.matches("[a-z0-9]+");
        List<MedicineNameIndex> rows;
        try {
            rows = indexMapper.selectList(null);
        } catch (Exception e) {
            return List.of();
        }
        if (rows == null || rows.isEmpty()) {
            // 表为空时尝试即时重建一次
            try {
                rebuildAll();
                rows = indexMapper.selectList(null);
            } catch (Exception ignore) {
                return List.of();
            }
        }
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }

        Map<Long, Double> bestScore = new HashMap<>();
        for (MedicineNameIndex row : rows) {
            double score = score(q, qTokens, asciiQuery, row);
            if (score > 0) {
                bestScore.merge(row.getLibraryId(), score, Math::max);
            }
        }
        List<Long> ids = bestScore.entrySet().stream()
                .filter(e -> e.getValue() >= 55)
                .sorted(Map.Entry.<Long, Double>comparingByValue().reversed())
                .limit(Math.max(1, limit))
                .map(Map.Entry::getKey)
                .toList();
        if (ids.isEmpty()) {
            return List.of();
        }
        List<MedicineLibrary> libs = libraryMapper.selectBatchIds(ids);
        Map<Long, MedicineLibrary> byId = new HashMap<>();
        for (MedicineLibrary lib : libs) {
            byId.put(lib.getId(), lib);
        }
        List<MedicineLibrary> ordered = new ArrayList<>();
        for (Long id : ids) {
            if (byId.containsKey(id)) {
                ordered.add(byId.get(id));
            }
        }
        return ordered;
    }

    private double score(String q, Set<String> qTokens, boolean asciiQuery, MedicineNameIndex row) {
        String name = row.getNormalizedName() == null ? "" : row.getNormalizedName();
        if (name.isEmpty()) {
            return 0;
        }
        if (name.equals(q)) {
            return 100;
        }
        if (name.contains(q) || q.contains(name)) {
            return 86;
        }
        if (asciiQuery) {
            if (row.getPinyin() != null && row.getPinyin().startsWith(q)) {
                return 82;
            }
            if (row.getPinyinInitials() != null && row.getPinyinInitials().startsWith(q)) {
                return 78;
            }
        }
        double best = 0;
        Set<String> rowTokens = new HashSet<>(StrUtil.split(row.getTokens() == null ? "" : row.getTokens(), ' '));
        int matched = 0;
        for (String t : qTokens) {
            if (rowTokens.contains(t)) {
                matched++;
            }
        }
        if (!qTokens.isEmpty()) {
            double coverage = matched * 1.0 / qTokens.size();
            if (matched >= 2 || coverage >= 0.4) {
                best = Math.max(best, 55 + 35 * coverage);
            }
        }
        double sim = similarity(q, name);
        if (sim >= 0.55) {
            best = Math.max(best, 40 + 40 * sim);
        }
        return best;
    }

    private static double similarity(String a, String b) {
        int dist = levenshtein(a, b);
        int max = Math.max(a.length(), b.length());
        return max == 0 ? 0 : 1.0 - dist * 1.0 / max;
    }

    private static int levenshtein(String a, String b) {
        int[] prev = new int[b.length() + 1];
        int[] cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] tmp = prev;
            prev = cur;
            cur = tmp;
        }
        return prev[b.length()];
    }

    public static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Punct}，。、（）()【】\\[\\]·]", "");
        return s.replaceAll("[^a-z0-9\\u4e00-\\u9fa5]", "");
    }

    public static String stripDosage(String raw) {
        String s = raw == null ? "" : raw.trim();
        boolean changed = true;
        while (changed) {
            changed = false;
            for (String w : DOSAGE_WORDS) {
                if (s.length() > w.length() && s.endsWith(w)) {
                    s = s.substring(0, s.length() - w.length());
                    changed = true;
                    break;
                }
            }
        }
        return s;
    }

    private static Set<String> ngrams(String s) {
        Set<String> set = new LinkedHashSet<>();
        if (s == null) {
            return set;
        }
        for (int n = 2; n <= 4; n++) {
            for (int i = 0; i + n <= s.length(); i++) {
                set.add(s.substring(i, i + n));
            }
        }
        return set;
    }

    private static String pinyin(String raw) {
        StringBuilder sb = new StringBuilder();
        for (char c : raw.toCharArray()) {
            if (c >= 0x4e00 && c <= 0x9fa5) {
                String[] arr = PinyinHelper.toHanyuPinyinStringArray(c);
                if (arr != null && arr.length > 0) {
                    sb.append(arr[0].replaceAll("[1-5]", ""));
                }
            } else if (Character.isLetterOrDigit(c)) {
                sb.append(Character.toLowerCase(c));
            }
        }
        return sb.toString();
    }

    private static String initials(String raw) {
        StringBuilder sb = new StringBuilder();
        for (char c : raw.toCharArray()) {
            if (c >= 0x4e00 && c <= 0x9fa5) {
                String[] arr = PinyinHelper.toHanyuPinyinStringArray(c);
                if (arr != null && arr.length > 0) {
                    sb.append(arr[0].charAt(0));
                }
            } else if (Character.isLetterOrDigit(c)) {
                sb.append(Character.toLowerCase(c));
            }
        }
        return sb.toString();
    }
}
