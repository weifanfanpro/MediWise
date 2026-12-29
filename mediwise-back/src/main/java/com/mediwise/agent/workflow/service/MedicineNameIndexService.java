package com.mediwise.agent.workflow.service;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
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

    /** 常见剂型后缀词，用于生成去除剂型后的药品名变体（数组顺序影响循环剥离时的后缀匹配顺序） */
    private static final String[] DOSAGE_WORDS = {
            "颗粒", "胶囊", "口服液", "注射液", "片剂", "糖浆", "软膏", "乳膏", "滴眼液",
            "喷雾剂", "凝胶", "冲剂", "合剂", "溶液", "缓释片", "分散片", "咀嚼片", "片", "丸", "散", "贴", "栓"
    };

    /** 药品名索引表 Mapper，负责索引行的清空、查询和写入 */
    private final MedicineNameIndexMapper indexMapper;
    /** 药品库 Mapper，负责读取全量药品及按命中主键回查完整记录 */
    private final MedicineLibraryMapper libraryMapper;

    /**
     * 应用启动完成后触发全量索引重建；表尚未创建或 SQL 脚本未执行等异常仅记录告警，不阻断应用启动。
     * 索引表结构本身由 {@code phase0_workflow_upgrade.sql} 预先创建。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void rebuildOnStartup() {
        try {
            rebuildAll();
        } catch (Exception e) {
            log.warn("药品名索引重建跳过（请确认已执行 phase0_workflow_upgrade.sql）: {}", e.getMessage());
        }
    }

    /**
     * 在本服务实例内串行地全量重建药品名索引：先清空索引表，再为每个药品写入商品名、通用名及去剂型变体。
     * <p>索引覆盖全部药品库记录，不按 {@code status} 过滤；本方法未声明事务，中途异常可能留下部分重建结果，
     * 但下次检索发现表为空时可自动再次触发重建。</p>
     *
     * @return 实际写入的索引行数（含同一药品的多个名称变体）
     */
    public synchronized int rebuildAll() {
        indexMapper.delete(null);
        // status 仅是向量知识库同步标记而非上下架开关：名称索引覆盖全部药品库记录，支撑 MySQL 优先检索
        List<MedicineLibrary> libraries = libraryMapper.selectList(new LambdaQueryWrapper<MedicineLibrary>());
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
     * 模糊检索候选药品库记录：全量加载名称索引并在内存打分，同一药品取各名称行最高分，
     * 仅保留得分不低于 55 的候选，按分数降序截取后回查 MySQL 并保持该顺序返回。
     * <p>归一化查询词不足 2 个字符时直接返回空列表；索引表为空时会尝试同步重建一次。</p>
     *
     * @param rawQuery 原始查询词（支持中文药名、拼音或拼音首字母）
     * @param limit    期望返回的最大条数；小于 1 时按 1 处理
     * @return 按相关度排序的药品库记录列表；查询词无效、无命中或索引读取/重建失败时返回空列表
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
        // 纯字母数字查询额外启用拼音和首字母前缀匹配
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
        // 55 分为候选准入阈值，避免低相关名称进入药品确认卡片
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

    /**
     * 计算单行名称索引与查询词的匹配得分，取精确、包含、拼音/首字母前缀、n-gram 覆盖率和编辑距离相似度中的最高分。
     *
     * @param q          归一化后的查询词
     * @param qTokens    查询词的 2~4 字符 n-gram 集合
     * @param asciiQuery 查询词是否仅由小写字母或数字组成
     * @param row        待评分的名称索引行
     * @return 匹配分数；归一化名为空时返回 0，其余规则满分依次为 100、86、82、78，模糊规则可达 90 或 80
     */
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

    /**
     * 基于 Levenshtein 编辑距离计算归一化相似度。
     *
     * @param a 字符串 a
     * @param b 字符串 b
     * @return 1 - 编辑距离 / 最大长度；两串均为空时返回 0
     */
    private static double similarity(String a, String b) {
        int dist = levenshtein(a, b);
        int max = Math.max(a.length(), b.length());
        return max == 0 ? 0 : 1.0 - dist * 1.0 / max;
    }

    /**
     * 使用双滚动数组动态规划计算两字符串的 Levenshtein 编辑距离（插入、删除、替换代价均为 1）。
     *
     * @param a 字符串 a
     * @param b 字符串 b
     * @return 最短编辑距离
     */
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

    /**
     * 归一化药品名：转小写，剔除常见中英文标点、空白，最终仅保留小写字母、数字和常用汉字。
     *
     * @param raw 原始名称
     * @return 归一化字符串；输入为 null 时返回空串
     */
    public static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Punct}，。、（）()【】\\[\\]·]", "");
        return s.replaceAll("[^a-z0-9\\u4e00-\\u9fa5]", "");
    }

    /**
     * 循环剥离药品名末尾的剂型词（如颗粒、胶囊、缓释片等），直到末尾不再命中或剩余长度不大于剂型词长度。
     *
     * @param raw 原始药品名
     * @return 去除剂型后缀后的名称；输入为 null 时返回空串
     */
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

    /**
     * 生成字符串长度 2 到 4 的连续子串集合（去重并保持首次出现顺序）。
     *
     * @param s 输入字符串
     * @return n-gram 集合；输入为 null 或长度小于 2 时为空集合
     */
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

    /**
     * 将中文逐字转换为无声调全拼并拼接；多音字取 pinyin4j 返回的首个读音，字母和数字转小写保留，其余字符忽略。
     *
     * @param raw 原始文本
     * @return 拼接后的无声调全拼
     */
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

    /**
     * 提取拼音首字母串：汉字取首个拼音读音首字母，字母和数字转小写保留，其余字符忽略。
     *
     * @param raw 原始文本
     * @return 拼音首字母及保留字母数字组成的字符串
     */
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
