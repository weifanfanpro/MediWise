package com.mediwise.common.constant;

/**
 * 应用内业务状态码、枚举取值与 Redis Key 前缀等全局常量。
 *
 * @author mediwise
 * @date 2026/12/10
 */
public class AppConstants {
    /** 新用户注册赠送的初始积分（单位：分） */
    public static final int NEW_USER_POINTS = 1000;
    /** 单次按时服药打卡奖励积分（单位：分） */
    public static final int TAKE_MEDICINE_POINTS = 1;

    /** 服药状态：未到可打卡窗口（不可打卡） */
    public static final String STATUS_NOT_YET = "notYet";
    /** 服药状态：处于可打卡窗口内（待服，可打卡） */
    public static final String STATUS_DUE = "due";
    /** 服药状态：已超过可打卡窗口（逾期，不可打卡） */
    public static final String STATUS_OVERDUE = "overdue";
    /** 服药状态：当日该次已完成打卡 */
    public static final String STATUS_TAKEN = "taken";

    /** 提醒重复模式：每天重复 */
    public static final String REPEAT_EVERYDAY = "everyday";
    /** 提醒重复模式：工作日（周一至周五）重复 */
    public static final String REPEAT_WEEKDAY = "weekday";
    /** 提醒重复模式：自定义星期重复（见 customWeekdays） */
    public static final String REPEAT_CUSTOM = "custom";

    /** 家庭绑定关系状态：已接受，可查看家人数据 */
    public static final String FAMILY_ACCEPTED = "accepted";
    /** 家庭绑定关系状态：邀请已发出，待对方接受 */
    public static final String FAMILY_PENDING = "pending";

    /** 待激活药品状态：待确认，尚未写入正式药箱 */
    public static final String PENDING_STATUS = "pending";
    /** 待激活药品状态：已确认激活并加入药箱 */
    public static final String ACTIVATED_STATUS = "activated";
    /** 待激活药品状态：已被用户忽略 */
    public static final String IGNORED_STATUS = "ignored";

    /** 订单状态：已创建待支付 */
    public static final String ORDER_CREATED = "created";
    /** 订单状态：已支付待配货 */
    public static final String ORDER_PAID = "paid";
    /** 订单状态：配货/打包中 */
    public static final String ORDER_PACKING = "packing";
    /** 订单状态：配送中 */
    public static final String ORDER_SHIPPING = "shipping";
    /** 订单状态：已送达完成 */
    public static final String ORDER_DELIVERED = "delivered";

    /** Redis Key 前缀：App 当前会话 token，完整键为 {@code auth:token:<userId>} */
    public static final String REDIS_TOKEN_PREFIX = "auth:token:";
    /** Redis Key 前缀：用户资料缓存，拼接用户主键 */
    public static final String REDIS_USER_PROFILE = "user:profile:";
    /** Redis Key 前缀：看板聚合数据缓存，拼接用户主键等维度 */
    public static final String REDIS_DASHBOARD = "dashboard:";
    /** Redis Key 前缀：漏服统计缓存，拼接用户主键 */
    public static final String REDIS_MISSED_STATS = "missed-stats:";
    /** Redis Key 前缀：低库存预警列表缓存，拼接用户主键 */
    public static final String REDIS_LOW_STOCK = "low-stock:";
    /** Redis Key 前缀：药品库列表缓存，拼接分页/筛选条件 */
    public static final String REDIS_MEDICINE_LIBRARY_LIST = "medicine-library:list:";
    /** Redis Key 前缀：药品库搜索结果缓存，拼接检索关键词 */
    public static final String REDIS_MEDICINE_LIBRARY_SEARCH = "medicine-library:search:";
    /** Redis Key：积分商城商品列表缓存（固定键，不带后缀） */
    public static final String REDIS_MALL_PRODUCTS = "mall:products";
    /** Redis Key 前缀：用户积分余额缓存，拼接用户主键 */
    public static final String REDIS_POINTS_BALANCE = "points:balance:";
    /** Redis Key 前缀：药品图片识别限流计数，拼接用户主键 */
    public static final String REDIS_RATE_RECOGNIZE = "rate:recognize:";
    /** Redis Key 前缀：AI 对话每日限流计数，拼接用户主键与日期 */
    public static final String REDIS_RATE_AI_CHAT = "rate:ai-chat:";
    /** Redis Key 前缀：管理端登录会话 token，拼接会话标识 */
    public static final String REDIS_ADMIN_SESSION = "admin:session:";
    /** Redis Key 前缀：附近药店查询结果缓存，拼接位置与半径等参数 */
    public static final String REDIS_PHARMACY_CACHE = "pharmacy:cache:";

    /** 用法枚举：口服 */
    public static final String USAGE_ORAL = "oral";
    /** 用法枚举：外用涂抹 */
    public static final String USAGE_TOPICAL = "topical";
    /** 用法枚举：滴眼/眼部用药 */
    public static final String USAGE_EYE = "eye";
    /** 用法枚举：滴鼻/鼻腔用药 */
    public static final String USAGE_NOSE = "nose";
    /** 用法枚举：吸入 */
    public static final String USAGE_INHALATION = "inhalation";
    /** 用法枚举：注射 */
    public static final String USAGE_INJECTION = "injection";
    /** 用法枚举：其他用法 */
    public static final String USAGE_OTHER = "other";

    /** 餐时枚举：不限餐时 */
    public static final String MEAL_NONE = "none";
    /** 餐时枚举：饭前 */
    public static final String MEAL_BEFORE = "before";
    /** 餐时枚举：饭后 */
    public static final String MEAL_AFTER = "after";
    /** 餐时枚举：空腹 */
    public static final String MEAL_EMPTY = "empty";

    /** 时段枚举：早晨 */
    public static final String SLOT_MORNING = "morning";
    /** 时段枚举：中午 */
    public static final String SLOT_NOON = "noon";
    /** 时段枚举：晚上 */
    public static final String SLOT_EVENING = "evening";

    /** 管理员角色：超级管理员，拥有管理员管理与系统配置权限（与管理端前端约定一致） */
    public static final String ROLE_SUPER_ADMIN = "super_admin";
    /** 管理员角色：运营人员，负责商品、内容与日常运营 */
    public static final String ROLE_OPERATOR = "operator";
    /** 管理员角色：客服人员，负责用户咨询与订单协助 */
    public static final String ROLE_CS = "cs";
    /** 管理员角色：技术运维，负责知识库、任务与技术排查 */
    public static final String ROLE_TECH = "tech";
    /** 管理员角色：财务人员，负责订单与积分财务核对 */
    public static final String ROLE_FINANCE = "finance";

    /** 药品库 status：已写入依尼知识库 */
    public static final String LIB_STATUS_IN_KB = "in_kb";
    /** 药品库 status：尚未写入知识库 */
    public static final String LIB_STATUS_NOT_IN_KB = "not_in_kb";
}
