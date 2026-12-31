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
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 药品名结构化索引服务：内存快照打分检索 + Aho-Corasick 词表多药抽取 + 增量维护。
 * <p>设计参考开源词典匹配方案（spaCy PhraseMatcher 基于 AC 自动机做线性词典扫描、HanLP AC 分词词典）：
 * 内存快照通过 volatile 一次性发布，读请求零锁、不查全表；管理端药品增删改通过
 * {@link #upsertLibraryIndex(MedicineLibrary)} / {@link #removeLibraryIndex(Long)} 同步更新内存与
 * {@code medicine_name_index} 表，无需重启生效。模糊打分收紧编辑距离上限，避免半拼写相似的错药混入候选。</p>
 *
 * @author mediwise
 * @date 2026/12/31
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

    /** 候选准入最低得分阈值 */
    private static final double MIN_CANDIDATE_SCORE = 55.0;

    /** 药品名索引表 Mapper，负责索引行的查询、写入和删除 */
    private final MedicineNameIndexMapper indexMapper;
    /** 药品库 Mapper，负责读取药品库主数据与按命中主键回查完整记录 */
    private final MedicineLibraryMapper libraryMapper;

    /** 按 libraryId 维护的当前索引行缓存，写入操作在 synchronized 块内更新，配合快照发布供读线程使用 */
    private final Map<Long, List<MedicineNameIndex>> rowsByLibraryId = new LinkedHashMap<>();

    /** 当前不可变检索快照（打分列表 + AC 自动机），构建完成后原子替换；null 表示尚未初始化 */
    private volatile IndexSnapshot snapshot;

    /** 批量更新深度计数，仅在 synchronized 块内修改；>0 时暂缓全量快照重建 */
    private int batchDepth = 0;

    /**
     * 应用启动完成后触发全量索引重建与内存快照加载；表尚未创建等异常仅记录告警，不阻断应用启动。
     * 即使 {@code medicine_name_index} 表写入失败，也会尽力从 {@code medicine_library} 建立内存快照。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void rebuildOnStartup() {
        try {
            rebuildAll();
        } catch (Exception e) {
            log.warn("药品名索引重建跳过（将按需尝试内存快照加载）: {}", e.getMessage());
        }
    }

    /**
     * 全量重建 {@code medicine_name_index} 表与内存检索快照：先从药品库主表构建词条，
     * 再尽力刷新索引表，最后原子发布新快照。即便索引表操作异常，内存快照也已就绪。
     *
     * @return 实际生成或写入的索引词条数
     */
    public synchronized int rebuildAll() {
        List<MedicineLibrary> libraries = libraryMapper.selectList(new LambdaQueryWrapper<MedicineLibrary>());
        Map<Long, List<MedicineNameIndex>> fresh = new LinkedHashMap<>();
        List<MedicineNameIndex> allRows = new ArrayList<>();
        int libraryCount = 0;
        for (MedicineLibrary lib : libraries) {
            if (lib == null || lib.getId() == null) {
                continue;
            }
            List<MedicineNameIndex> libRows = buildIndexRows(lib);
            fresh.put(lib.getId(), libRows);
            allRows.addAll(libRows);
            libraryCount++;
        }
        rowsByLibraryId.clear();
        rowsByLibraryId.putAll(fresh);
        snapshot = new IndexSnapshot(flatten(rowsByLibraryId), new AhoCorasick(allRows));

        try {
            indexMapper.delete(null);
            for (MedicineNameIndex row : allRows) {
                indexMapper.insert(row);
            }
            log.info("药品名索引全量重建完成: libraries={}, rows={}", libraryCount, allRows.size());
        } catch (Exception e) {
            log.warn("medicine_name_index 表刷新失败（内存快照已生效）: {}", e.getMessage());
        }
        return allRows.size();
    }

    /**
     * 单条药品库记录变更后增量同步索引：更新内存中该药品的词条、原子发布新快照，并同步替换索引表对应行。
     * <p>所有持久层异常均只记告警，不影响 {@code medicine_library} 主表已完成的写入。</p>
     *
     * @param lib 已保存完成的药品库记录（须含非空 id）
     */
    public void upsertLibraryIndex(MedicineLibrary lib) {
        if (lib == null || lib.getId() == null) {
            return;
        }
        List<MedicineNameIndex> libRows = buildIndexRows(lib);
        synchronized (this) {
            rowsByLibraryId.put(lib.getId(), libRows);
            if (batchDepth == 0) {
                snapshot = new IndexSnapshot(flatten(rowsByLibraryId), new AhoCorasick(flatten(rowsByLibraryId)));
            } else {
                snapshot = null;
            }
        }
        try {
            indexMapper.delete(new LambdaQueryWrapper<MedicineNameIndex>()
                    .eq(MedicineNameIndex::getLibraryId, lib.getId()));
            for (MedicineNameIndex row : libRows) {
                indexMapper.insert(row);
            }
        } catch (Exception e) {
            log.warn("增量同步药品名索引表失败（内存快照已更新）: libraryId={}, err={}", lib.getId(), e.getMessage());
        }
    }

    /**
     * 药品库记录删除后同步移除索引：从内存词条与索引表中移除该药品并刷新快照。
     *
     * @param libraryId 被删除的药品库主键；null 时忽略
     */
    public void removeLibraryIndex(Long libraryId) {
        if (libraryId == null) {
            return;
        }
        synchronized (this) {
            rowsByLibraryId.remove(libraryId);
            if (batchDepth == 0) {
                snapshot = new IndexSnapshot(flatten(rowsByLibraryId), new AhoCorasick(flatten(rowsByLibraryId)));
            } else {
                snapshot = null;
            }
        }
        try {
            indexMapper.delete(new LambdaQueryWrapper<MedicineNameIndex>()
                    .eq(MedicineNameIndex::getLibraryId, libraryId));
        } catch (Exception e) {
            log.warn("删除药品名索引行失败: libraryId={}, err={}", libraryId, e.getMessage());
        }
    }

    /**
     * 开启批量索引更新（如 Excel 导入场景）：期间多次 upsert 只在最后一批结束时重建一次内存快照，
     * 避免逐行重复全量构建 AC 自动机。与 {@link #endBatchUpdate()} 成对使用。
     */
    public synchronized void beginBatchUpdate() {
        batchDepth++;
    }

    /**
     * 结束批量索引更新：当批量深度归零且快照被标记失效时，统一重建一次内存快照。
     */
    public synchronized void endBatchUpdate() {
        batchDepth = Math.max(0, batchDepth - 1);
        if (batchDepth == 0 && snapshot == null) {
            snapshot = new IndexSnapshot(flatten(rowsByLibraryId), new AhoCorasick(flatten(rowsByLibraryId)));
        }
    }

    /**
     * 使用 Aho-Corasick 自动机在文本中一次性抽取全部命中药品词（多模式匹配，复杂度与文本长度近似线性）。
     * <p>重叠匹配按“从左到右、同起点取最长”去重，避免「布洛芬缓释胶囊」被同时拆成「布洛芬」+「布洛芬缓释胶囊」两个药。</p>
     *
     * @param text 用户输入文本（可空）
     * @return 按在原文中出现顺序排列的命中药品名称（去重，最多 10 个）
     */
    public List<String> extractEntitiesInText(String text) {
        if (!StringUtils.hasText(text)) {
            return List.of();
        }
        IndexSnapshot snap = currentSnapshot();
        if (snap == null || snap.ac() == null) {
            return List.of();
        }
        List<AhoCorasick.Match> matches = snap.ac().findAll(text);
        List<String> result = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        int lastEnd = -1;
        for (AhoCorasick.Match m : matches) {
            if (m.start() < lastEnd) {
                continue;
            }
            String display = m.displayName();
            if (StringUtils.hasText(display) && seen.add(display)) {
                result.add(display);
            }
            lastEnd = m.end() + 1;
            if (result.size() >= 10) {
                break;
            }
        }
        return result;
    }

    /**
     * 按药品库主键精确读取药品记录（供药品卡片入口按 libraryId 取准确药名，不走整句模糊搜索）。
     *
     * @param libraryId 药品库主键
     * @return 药品记录；id 为空、不存在或查询异常时返回 null
     */
    public MedicineLibrary findLibraryById(Long libraryId) {
        if (libraryId == null) {
            return null;
        }
        try {
            return libraryMapper.selectById(libraryId);
        } catch (Exception e) {
            log.warn("按 libraryId 查询药品失败: libraryId={}, err={}", libraryId, e.getMessage());
            return null;
        }
    }

    /**
     * 模糊检索候选药品库记录：直接基于内存快照行打分（不每次全表查库），同一药品取各名称行最高分，
     * 仅保留得分不低于 55 的候选，按分数降序截取后回查 MySQL 并保持该顺序返回。
     * <p>快照尚未初始化时先尝试全量加载；若内存无命中或需兜底新未入缓存记录，由调用方决定是否补充 MySQL 查询。</p>
     *
     * @param rawQuery 原始查询词（支持中文药名、拼音或拼音首字母）
     * @param limit    期望返回的最大条数；小于 1 时按 1 处理
     * @return 按相关度排序的药品库记录列表；查询词无效、无命中时返回空列表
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

        IndexSnapshot snap = currentSnapshot();
        if (snap == null) {
            return List.of();
        }

        Map<Long, Double> bestScore = new HashMap<>();
        for (MedicineNameIndex row : snap.scoredRows()) {
            double score = score(q, qTokens, asciiQuery, row);
            if (score > 0) {
                bestScore.merge(row.getLibraryId(), score, Math::max);
            }
        }
        List<Long> ids = bestScore.entrySet().stream()
                .filter(e -> e.getValue() >= MIN_CANDIDATE_SCORE)
                .sorted(Map.Entry.<Long, Double>comparingByValue().reversed())
                .limit(Math.max(1, Math.min(50, limit)))
                .map(Map.Entry::getKey)
                .toList();
        if (ids.isEmpty()) {
            return List.of();
        }
        try {
            List<MedicineLibrary> libs = libraryMapper.selectBatchIds(ids);
            Map<Long, MedicineLibrary> byId = new HashMap<>();
            for (MedicineLibrary lib : libs) {
                if (lib != null) {
                    byId.put(lib.getId(), lib);
                }
            }
            List<MedicineLibrary> ordered = new ArrayList<>();
            for (Long id : ids) {
                if (byId.containsKey(id)) {
                    ordered.add(byId.get(id));
                }
            }
            return ordered;
        } catch (Exception e) {
            log.warn("药品索引命中后回查药品库失败: {}", e.getMessage());
            return List.of();
        }
    }

    /**
     * 获取当前内存快照；为空时懒加载一次全量快照（优先读库主表，避免索引表为空导致不可用）。
     *
     * @return 非 null 快照；药品库读取异常且无旧快照时返回 null
     */
    private IndexSnapshot currentSnapshot() {
        IndexSnapshot snap = snapshot;
        if (snap != null) {
            return snap;
        }
        synchronized (this) {
            if (snapshot == null) {
                try {
                    List<MedicineLibrary> libraries = libraryMapper.selectList(new LambdaQueryWrapper<MedicineLibrary>());
                    Map<Long, List<MedicineNameIndex>> fresh = new LinkedHashMap<>();
                    for (MedicineLibrary lib : libraries) {
                        if (lib != null && lib.getId() != null) {
                            fresh.put(lib.getId(), buildIndexRows(lib));
                        }
                    }
                    rowsByLibraryId.clear();
                    rowsByLibraryId.putAll(fresh);
                    List<MedicineNameIndex> all = flatten(rowsByLibraryId);
                    snapshot = new IndexSnapshot(all, new AhoCorasick(all));
                } catch (Exception e) {
                    log.warn("药品名内存索引初始化失败: {}", e.getMessage());
                }
            }
            return snapshot;
        }
    }

    /**
     * 构建单个药品对应的全部名称索引行（商品名、通用名、去剂型变体），不依赖数据库索引表预存内容。
     *
     * @param lib 药品库记录
     * @return 该药品的索引行列表
     */
    private List<MedicineNameIndex> buildIndexRows(MedicineLibrary lib) {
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
        List<MedicineNameIndex> rows = new ArrayList<>();
        int i = 0;
        for (String name : names) {
            MedicineNameIndex row = new MedicineNameIndex();
            row.setLibraryId(lib.getId());
            row.setName(name);
            row.setNameType(i == 0 && name.equals(lib.getTradeName()) ? "trade"
                    : name.equals(lib.getGenericName()) ? "generic" : "variant");
            row.setNormalizedName(normalize(name));
            row.setTokens(String.join(" ", ngrams(row.getNormalizedName())));
            row.setPinyin(pinyin(name));
            row.setPinyinInitials(initials(name));
            row.setUpdatedAt(LocalDateTime.now());
            rows.add(row);
            i++;
        }
        return rows;
    }

    /**
     * 将按 libraryId 分组的行列表展开为平坦列表（空分组过滤）。
     *
     * @param grouped 分组后的索引行 Map
     * @return 平坦索引行列表
     */
    private List<MedicineNameIndex> flatten(Map<Long, List<MedicineNameIndex>> grouped) {
        List<MedicineNameIndex> all = new ArrayList<>();
        for (List<MedicineNameIndex> rows : grouped.values()) {
            all.addAll(rows);
        }
        return all;
    }

    /**
     * 计算单行名称索引与查询词的匹配得分：精确、包含、拼音前缀优先；模糊编辑距离按最大允许编辑次数限制，
     * 避免旧版 0.55 相似度下限导致半匹配词大量混入候选（准入分 55）。
     *
     * @param q          归一化后的查询词
     * @param qTokens    查询词的 2~4 字符 n-gram 集合
     * @param asciiQuery 查询词是否仅由小写字母或数字组成
     * @param row        待评分的名称索引行
     * @return 匹配分数；归一化名为空时返回 0
     */
    private double score(String q, Set<String> qTokens, boolean asciiQuery, MedicineNameIndex row) {
        String name = row.getNormalizedName() == null ? "" : row.getNormalizedName();
        if (name.isEmpty()) {
            return 0;
        }
        if (name.equals(q)) {
            return 100;
        }
        // 整句长度超 20 时不做“包含即高分”，防止长句里任意两字药名都拿 86 分挤掉真正目标
        if ((name.contains(q) || q.contains(name)) && (q.length() <= 20 || name.length() >= 4)) {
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
            if (matched >= 2 && coverage >= 0.4) {
                best = Math.max(best, 55 + 30 * coverage);
            }
        }
        // 编辑距离按最大允许次数限制（短词 1 次、长词 2 次），单纯形近错词不会轻易过线
        int maxDist = q.length() <= 5 ? 1 : 2;
        int dist = levenshteinWithLimit(q, name, maxDist);
        if (dist >= 0) {
            double sim = 1.0 - (double) dist / Math.max(q.length(), name.length());
            best = Math.max(best, 60 + 30 * sim);
        }
        return best;
    }

    /**
     * 带最大距离阈值的 Levenshtein 计算：超过 {@code maxDistance} 时提前剪枝返回 -1。
     *
     * @param a           字符串 a
     * @param b           字符串 b
     * @param maxDistance 允许的最大编辑距离
     * @return 实际编辑距离（不超过上限时）；超过上限或无需计算时返回 -1
     */
    private static int levenshteinWithLimit(String a, String b, int maxDistance) {
        if (Math.abs(a.length() - b.length()) > maxDistance) {
            return -1;
        }
        int[] prev = new int[b.length() + 1];
        int[] cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            prev[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            int rowMin = cur[0];
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
                rowMin = Math.min(rowMin, cur[j]);
            }
            if (rowMin > maxDistance) {
                return -1;
            }
            int[] tmp = prev;
            prev = cur;
            cur = tmp;
        }
        return prev[b.length()] <= maxDistance ? prev[b.length()] : -1;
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

    /**
     * 不可变索引检索快照：预构建的打分词条列表与 AC 多模式匹配自动机。
     *
     * @param scoredRows 用于打分排序的索引词条列表
     * @param ac         用于线性多模式匹配的 AC 自动机
     * @author mediwise
     * @date 2026/12/31
     */
    private record IndexSnapshot(List<MedicineNameIndex> scoredRows, AhoCorasick ac) {
    }

    /**
     * 基于小写文本构建的 Aho-Corasick 自动机：支持 fail 指针回退与后缀匹配输出传递。
     * 构建完成后不再修改，可被多线程并发只读访问。
     *
     * @author mediwise
     * @date 2026/12/31
     */
    private static class AhoCorasick {
        /** 各节点转移边表（字符 → 目标节点下标） */
        private final List<Map<Character, Integer>> next = new ArrayList<>();
        /** 各节点 fail 指针 */
        private final List<Integer> fail = new ArrayList<>();
        /** 各节点匹配的完整模式串（已沿 fail 链合并后缀输出） */
        private final List<List<Integer>> outputs = new ArrayList<>();
        /** 模式 id 对应的小写模式长度 */
        private final List<Integer> patternLengths = new ArrayList<>();
        /** 模式 id 对应的展示药品词（原始大小写去首尾空白） */
        private final List<String> patternDisplays = new ArrayList<>();

        /**
         * 从索引行集合构建 AC 自动机：取行中的原始名称（长度 ≥2）去重后插入并 BFS 构建 fail 与输出链。
         *
         * @param rows 索引行列表
         */
        AhoCorasick(List<MedicineNameIndex> rows) {
            next.add(new HashMap<>());
            fail.add(0);
            outputs.add(new ArrayList<>());

            Map<String, String> displayByLower = new LinkedHashMap<>();
            for (MedicineNameIndex row : rows) {
                String name = row.getName() == null ? "" : row.getName().trim();
                if (name.length() < 2) {
                    continue;
                }
                displayByLower.putIfAbsent(name.toLowerCase(Locale.ROOT), name);
            }
            Map<String, Integer> patternIdByLower = new HashMap<>();
            for (Map.Entry<String, String> en : displayByLower.entrySet()) {
                String lower = en.getKey();
                patternIdByLower.put(lower, patternLengths.size());
                patternLengths.add(lower.length());
                patternDisplays.add(en.getValue());
                int state = 0;
                for (int i = 0; i < lower.length(); i++) {
                    char ch = lower.charAt(i);
                    Integer nxt = next.get(state).get(ch);
                    if (nxt == null) {
                        nxt = next.size();
                        next.add(new HashMap<>());
                        fail.add(0);
                        outputs.add(new ArrayList<>());
                        next.get(state).put(ch, nxt);
                    }
                    state = nxt;
                }
                outputs.get(state).add(patternIdByLower.get(lower));
            }

            List<Integer> queue = new ArrayList<>();
            for (Integer child : next.get(0).values()) {
                queue.add(child);
            }
            int head = 0;
            while (head < queue.size()) {
                int cur = queue.get(head++);
                for (Map.Entry<Character, Integer> en : next.get(cur).entrySet()) {
                    char ch = en.getKey();
                    int child = en.getValue();
                    queue.add(child);
                    int f = fail.get(cur);
                    while (f != 0 && !next.get(f).containsKey(ch)) {
                        f = fail.get(f);
                    }
                    Integer target = next.get(f).get(ch);
                    int targetState = target == null ? 0 : target;
                    fail.set(child, targetState == child ? 0 : targetState);
                    outputs.get(child).addAll(outputs.get(fail.get(child)));
                }
            }
        }

        /**
         * 在输入文本上扫描全部匹配，并预排成“起点升序、同起点长度降序”的顺序以便贪心选取最长不重叠词。
         *
         * @param rawText 原始文本
         * @return 排序后的候选命中列表
         */
        List<Match> findAll(String rawText) {
            String text = rawText.toLowerCase(Locale.ROOT);
            List<Match> found = new ArrayList<>();
            int state = 0;
            for (int i = 0; i < text.length(); i++) {
                char ch = text.charAt(i);
                Integer nxt = next.get(state).get(ch);
                while (nxt == null && state != 0) {
                    state = fail.get(state);
                    nxt = next.get(state).get(ch);
                }
                state = nxt == null ? 0 : nxt;
                for (Integer pid : outputs.get(state)) {
                    int len = patternLengths.get(pid);
                    found.add(new Match(i - len + 1, i, patternDisplays.get(pid)));
                }
            }
            found.sort(Comparator.comparingInt((Match m) -> m.start()).thenComparing(Comparator.comparingInt((Match m) -> m.end()).reversed()));
            return found;
        }

        /**
         * AC 单次命中区间记录。
         *
         * @param start       起始下标（含）
         * @param end         结束下标（含）
         * @param displayName 命中药品展示名
         * @author mediwise
         * @date 2026/12/31
         */
        record Match(int start, int end, String displayName) {
        }
    }
}
