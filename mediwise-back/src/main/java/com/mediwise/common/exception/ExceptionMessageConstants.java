package com.mediwise.common.exception;

/**
 * 异常处理说明常量类：集中管理业务异常、全局异常处理器与流式错误事件的提示文案。
 * <p>业务代码抛出异常或返回失败提示时引用本类常量，不在代码处直接书写提示文本；
 * 带参数的动态文案使用 {@code *_TEMPLATE} 模板配合 {@link String#format(String, Object...)}。</p>
 *
 * @author mediwise
 * @date 2026/12/24
 */
public final class ExceptionMessageConstants {

    /**
     * 常量类禁止实例化。
     */
    private ExceptionMessageConstants() {
    }

    // ===== 通用参数与权限 =====
    /** 参数不能为空 */
    public static final String PARAM_EMPTY = "参数不能为空";
    /** 计划信息不能为空 */
    public static final String PLAN_INFO_EMPTY = "计划信息不能为空";
    /** 无效的状态值 */
    public static final String STATUS_VALUE_INVALID = "无效的状态值";
    /** 状态值仅支持 active / disabled */
    public static final String STATUS_VALUE_ACTIVE_DISABLED = "无效的状态值，仅支持 active / disabled";
    /** 会话不存在 */
    public static final String CHAT_SESSION_NOT_FOUND = "会话不存在";
    /** 标题不能为空 */
    public static final String TITLE_REQUIRED = "标题不能为空";
    /** 参数校验失败且无具体提示时的兜底文案 */
    public static final String PARAM_CHECK_FAILED = "请检查填写内容是否正确";
    /** 接口不存在或方法不支持时的用户提示 */
    public static final String API_NOT_READY = "该功能暂未就绪，请稍后重试";
    /** 反馈投票值非法提示 */
    public static final String VOTE_VALUE_INVALID = "vote 只能为 1 或 -1";

    // ===== 认证与账号权限 =====
    /** 无效的角色 */
    public static final String ROLE_INVALID = "无效的角色";
    /** 用户名或密码错误 */
    public static final String USERNAME_PASSWORD_ERROR = "用户名或密码错误";
    /** 账号或密码错误 */
    public static final String ACCOUNT_PASSWORD_ERROR = "账号或密码错误";
    /** 密码长度不足提示 */
    public static final String PASSWORD_MIN_LENGTH = "密码至少 6 位";
    /** 请填写密码 */
    public static final String PASSWORD_REQUIRED = "请填写密码";
    /** 请填写用户名 */
    public static final String USERNAME_REQUIRED = "请填写用户名";
    /** 用户名已存在 */
    public static final String USERNAME_EXISTS = "用户名已存在";
    /** 账号已被注册 */
    public static final String ACCOUNT_ALREADY_REGISTERED = "该账号已被注册";
    /** 系统保留用户名 */
    public static final String USERNAME_RESERVED = "该用户名为系统保留";
    /** 账号已禁用 */
    public static final String ACCOUNT_DISABLED = "账号已禁用";
    /** 账号已被封禁 */
    public static final String ACCOUNT_BANNED = "账号已被禁用";
    /** Token 无效或已过期 */
    public static final String TOKEN_INVALID_OR_EXPIRED = "Token无效或已过期";
    /** 用户不存在 */
    public static final String USER_NOT_FOUND = "用户不存在";
    /** 管理员不存在 */
    public static final String ADMIN_NOT_FOUND = "管理员不存在";
    /** 管理员已存在 */
    public static final String ADMIN_EXISTS = "管理员已存在";

    // ===== 权限拦截 =====
    /** 通用无权操作提示 */
    public static final String OPERATION_FORBIDDEN = "无权操作";
    /** 未登录提示 */
    public static final String NOT_LOGGED_IN = "未登录";
    /** 无权修改药品 */
    public static final String PERMISSION_MODIFY_MEDICINE = "无权修改此药品";
    /** 无权删除药品 */
    public static final String PERMISSION_DELETE_MEDICINE = "无权删除此药品";
    /** 无权删除提醒 */
    public static final String PERMISSION_DELETE_REMINDER = "无权删除此提醒";
    /** 无权操作提醒 */
    public static final String PERMISSION_OPERATE_REMINDER = "无权操作此提醒";
    /** 无权操作药品 */
    public static final String PERMISSION_OPERATE_MEDICINE = "无权操作此药品";
    /** 无权查看统计数据 */
    public static final String PERMISSION_VIEW_STATS = "无权查看该统计数据";
    /** 无权解绑家庭关系 */
    public static final String PERMISSION_UNBIND = "无权解绑";
    /** 未绑定家庭关系时访问家人数据提示 */
    public static final String PERMISSION_FAMILY_ACCESS = "无权访问该用户数据，请先绑定家庭关系";

    // ===== 家庭关系 =====
    /** 不能绑定自己 */
    public static final String CANNOT_BIND_SELF = "不能绑定自己";
    /** 已绑定该成员 */
    public static final String ALREADY_BOUND_MEMBER = "已绑定该成员";
    /** 目标用户不存在 */
    public static final String TARGET_USER_NOT_FOUND = "目标用户不存在";
    /** 家庭关系不存在 */
    public static final String RELATION_NOT_FOUND = "关系不存在";
    /** 待激活药品不存在 */
    public static final String FAMILY_PENDING_NOT_FOUND = "待激活药品不存在";
    /** 待激活药品已处理 */
    public static final String FAMILY_PENDING_PROCESSED = "药品已处理";

    // ===== 药品与药箱 =====
    /** 药品不存在 */
    public static final String MEDICINE_NOT_FOUND = "药品不存在";
    /** 药品名称为空 */
    public static final String MEDICINE_NAME_EMPTY = "药品名称为空";
    /** 药品商品名称不能为空 */
    public static final String MEDICINE_PRODUCT_NAME_REQUIRED = "药品商品名称不能为空";
    /** 批准文号不能为空 */
    public static final String APPROVAL_NUMBER_REQUIRED = "批准文号不能为空";
    /** 药品 ID 不能为空 */
    public static final String MEDICINE_ID_REQUIRED = "药品 ID 不能为空";
    /** 用户 ID 不能为空 */
    public static final String USER_ID_REQUIRED = "用户 ID 不能为空";
    /** 药品库中不存在该药品 */
    public static final String LIBRARY_MEDICINE_NOT_FOUND = "药品库中不存在该药品";
    /** 药品库条目不存在 */
    public static final String LIBRARY_ITEM_NOT_FOUND = "药品库条目不存在";
    /** 写入药品库未获得主键 */
    public static final String LIBRARY_WRITE_NO_ID = "写入药品库失败，未获得主键";
    /** 写入药品库时商品名与通用名均空 */
    public static final String LIBRARY_WRITE_NAME_REQUIRED = "同时写入药品库时请填写商品名称或通用名称";
    /** 扫描药档已被药箱引用无法作废 */
    public static final String SCAN_ARCHIVE_REFERENCED = "该药品已加入药箱，无法作废扫描结果";
    /** Excel 无数据行 */
    public static final String EXCEL_NO_ROWS = "Excel 无数据行";
    /** Excel 扩展名限制提示 */
    public static final String EXCEL_FORMAT_UNSUPPORTED = "仅支持 .xlsx / .xls";
    /** 请上传 Excel 文件 */
    public static final String EXCEL_FILE_REQUIRED = "请上传 Excel 文件";
    /** 请选择要导入的药品 */
    public static final String IMPORT_MEDICINES_REQUIRED = "请选择要导入的药品";
    /** 统计数据不存在 */
    public static final String STAT_NOT_FOUND = "统计数据不存在";
    /** 请上传药品图片 */
    public static final String MEDICINE_IMAGE_REQUIRED = "请上传药品图片";
    /** 请至少上传一张药品图片 */
    public static final String MEDICINE_IMAGE_AT_LEAST_ONE = "请至少上传一张药品图片";
    /** 未能识别药品名称 */
    public static final String MEDICINE_NAME_UNRECOGNIZED = "未能识别药品名称，请换更清晰的图片";
    /** 药品名称缺失无法联网复查 */
    public static final String MEDICINE_NAME_REQUIRED_FOR_VERIFY = "药品名称缺失，无法联网复查";

    // ===== 提醒与打卡 =====
    /** 提醒不存在 */
    public static final String REMINDER_NOT_FOUND = "提醒不存在";
    /** 提醒时间无效 */
    public static final String REMINDER_TIME_INVALID = "提醒时间无效";
    /** 只能打卡当天的提醒 */
    public static final String CHECKIN_TODAY_ONLY = "只能打卡当天的提醒";
    /** 打卡已超过允许窗口 */
    public static final String CHECKIN_OVERDUE = "已超过打卡窗口，本次提醒已逾期";
    /** 未到打卡窗口提示模板：参数依次为计划时间、允许提前分钟数 */
    public static final String CHECKIN_NOT_DUE_TEMPLATE = "还未到服药时间，请于 %s 前后 %s 分钟内打卡";
    /** 单次上传图片数量上限模板：占位符为最大张数 */
    public static final String MAX_UPLOAD_IMAGES_TEMPLATE = "一次最多上传 %d 张图片";

    // ===== 积分商城与订单 =====
    /** 积分不足 */
    public static final String POINTS_INSUFFICIENT = "积分不足";
    /** 积分值不能为 0 */
    public static final String POINTS_VALUE_ZERO = "积分值不能为 0";
    /** 积分值不能为空 */
    public static final String POINTS_VALUE_REQUIRED = "积分值不能为空";
    /** 积分值无效 */
    public static final String POINTS_VALUE_INVALID = "积分值无效";
    /** 请填写调整原因 */
    public static final String ADJUST_REASON_REQUIRED = "请填写调整原因";
    /** 商品不存在 */
    public static final String PRODUCT_NOT_FOUND = "商品不存在";
    /** 商品名称不能为空 */
    public static final String PRODUCT_NAME_REQUIRED = "商品名称不能为空";
    /** 订单不存在 */
    public static final String ORDER_NOT_FOUND = "订单不存在";
    /** 订单已完成无法继续推进 */
    public static final String ORDER_ALREADY_FINISHED = "订单已完成，无法继续推进";

    // ===== 地址与地图 =====
    /** 地址不存在 */
    public static final String ADDRESS_NOT_FOUND = "地址不存在";
    /** 收货地址不存在 */
    public static final String RECEIVE_ADDRESS_NOT_FOUND = "收货地址不存在";
    /** 地图服务异常 */
    public static final String MAP_SERVICE_ERROR = "地图服务异常";
    /** 查询附近药店失败 */
    public static final String NEARBY_PHARMACY_FAILED = "查询附近药店失败";
    /** 地图未配置时的用户提示（AK 配置项写日志） */
    public static final String MAP_SERVICE_UNAVAILABLE = "地图服务暂不可用，请稍后重试";

    // ===== 图片上传 =====
    /** 仅支持上传图片 */
    public static final String IMAGE_TYPE_ONLY = "仅支持上传图片";
    /** 仅支持图片文件 */
    public static final String IMAGE_FILE_ONLY = "仅支持图片文件";
    /** 图片大小不能超过 5MB */
    public static final String IMAGE_SIZE_EXCEED_5MB = "图片大小不能超过 5MB";
    /** 请选择图片文件 */
    public static final String IMAGE_SELECT_REQUIRED = "请选择图片文件";
    /** 请选择要上传的图片 */
    public static final String UPLOAD_IMAGE_SELECT_REQUIRED = "请选择要上传的图片";
    /** 图片识别失败提示（模型错误详情只记日志） */
    public static final String IMAGE_RECOGNIZE_FAILED = "图片识别失败，请重试";

    // ===== AI 识别与联网 =====
    /** OCR 服务网络异常 */
    public static final String OCR_NETWORK_ERROR = "OCR 服务网络异常，请稍后重试";
    /** OCR 返回为空 */
    public static final String OCR_RESPONSE_EMPTY = "OCR 返回为空，请重试";
    /** 未能识别出文字 */
    public static final String OCR_TEXT_UNRECOGNIZED = "未能识别出文字，请换更清晰的药盒/说明书照片";
    /** AI 整理失败提示（模型错误详情只记日志） */
    public static final String AI_ORGANIZE_FAILED = "AI整理失败，请重试";
    /** AI 整理返回为空 */
    public static final String AI_ORGANIZE_EMPTY = "AI整理返回为空，请重试";
    /** AI 未能整理出药品信息 */
    public static final String AI_ORGANIZE_NO_MEDICINE = "AI未能整理出药品信息，请换更清晰的图片";
    /** AI 服务网络异常 */
    public static final String AI_NETWORK_ERROR = "AI服务网络异常，请检查网络后重试";
    /** AI 服务返回数据异常 */
    public static final String AI_RESPONSE_INVALID = "AI服务返回数据异常，请稍后重试";
    /** 联网搜索失败提示（搜索接口错误详情只记日志） */
    public static final String WEB_SEARCH_FAILED = "联网搜索失败，请稍后重试";
    /** 识别次数已达上限 */
    public static final String RECOGNIZE_RATE_LIMIT = "识别次数已达上限，请稍后再试";
    /** 请求过于频繁 */
    public static final String REQUEST_RATE_LIMIT = "请求过于频繁，请稍后再试";
    /** AI 配置缺失时的用户提示（具体配置项写日志） */
    public static final String AI_SERVICE_UNAVAILABLE = "AI 服务暂不可用，请稍后重试";

    // ===== 知识库与 RAG =====
    /** RAG 未启用无法列出文档 */
    public static final String RAG_LIST_DISABLED = "RAG 未启用，无法列出知识库文档";
    /** RAG 未启用无法删除文档 */
    public static final String RAG_DELETE_DISABLED = "RAG 未启用，无法删除知识库文档";
    /** 文档 ID 不能为空 */
    public static final String DOC_ID_REQUIRED = "文档 ID 不能为空";
    /** 无法解析旧文档 ID */
    public static final String OLD_DOC_ID_INVALID = "无法解析旧文档 ID";
    /** 未找到对应文档 */
    public static final String DOC_NOT_FOUND = "未找到对应文档，可能已删除";
    /** 知识库文档录入正文不能为空 */
    public static final String KB_DOC_CONTENT_REQUIRED = "知识正文内容不能为空，请填写要入库的长文本正文";
    /** 知识库写入失败提示（上游错误详情写日志） */
    public static final String KNOWLEDGE_INGEST_FAILED = "知识写入向量库失败，请检查 Embedding 服务后重试";
    /** 知识库查询失败提示（响应详情写日志） */
    public static final String KNOWLEDGE_LIST_FAILED = "知识库查询失败，请稍后重试";
    /** Agent 未启用提示（开关配置项写日志） */
    public static final String AGENT_NOT_ENABLED = "知识库功能暂未启用，请稍后再试";
    /** RAG 配置不完整提示（Nacos 配置项写日志） */
    public static final String RAG_CONFIG_INCOMPLETE = "知识库功能未配置，请联系管理员";
    /** 向量库未装配提示（组件名写日志） */
    public static final String VECTOR_STORE_UNAVAILABLE = "知识库服务暂不可用，请稍后重试";
    /** 删除知识库失败的用户提示（HTTP 状态与响应写日志） */
    public static final String KNOWLEDGE_DELETE_FAILED = "知识库删除失败，请稍后重试";

    // ===== 文件上传扩展与模板 =====
    /** 超级管理员创建权限提示 */
    public static final String ADMIN_CREATE_DENIED = "无权创建管理员";
    /** 超级管理员修改状态权限提示 */
    public static final String ADMIN_STATUS_DENIED = "无权修改管理员状态";
    /** 超级管理员删除权限提示 */
    public static final String ADMIN_DELETE_DENIED = "无权删除管理员";
    /** Excel 解析失败的用户提示（具体异常写日志） */
    public static final String EXCEL_PARSE_FAILED = "解析 Excel 失败，请检查文件格式是否正确";
    /** 对象存储上传失败提示（底层异常写日志） */
    public static final String MINIO_UPLOAD_FAILED = "文件上传失败，请稍后重试";
    /** 多商品兑换时商品缺失或下架提示 */
    public static final String REDEEM_PRODUCT_UNAVAILABLE = "部分商品不存在或已下架，请刷新后重试";
    /** 单商品库存不足模板，占位符为商品名称 */
    public static final String STOCK_INSUFFICIENT_TEMPLATE = "商品「%s」库存不足";
    /** AI 接口返回错误或 HTTP 异常时的用户提示 */
    public static final String AI_SERVICE_BUSY = "AI 服务繁忙，请稍后重试";
    /** AI 流式输出中断提示（异常堆栈写日志） */
    public static final String AI_STREAM_INTERRUPTED = "回复生成中断，请稍后重试";


    // ===== Bean Validation 参数注解提示 =====
    /** 药品名称非空校验提示 */
    public static final String MEDICINE_NAME_REQUIRED = "药品名称不能为空";
    /** 用户名非空校验提示 */
    public static final String USERNAME_NOT_BLANK = "用户名不能为空";
    /** 密码非空校验提示 */
    public static final String PASSWORD_NOT_BLANK = "密码不能为空";
    /** 聊天消息非空校验提示（去除英文字段名） */
    public static final String CHAT_MESSAGE_REQUIRED = "消息内容不能为空";
    /** 账号非空校验提示 */
    public static final String ACCOUNT_NOT_BLANK = "账号不能为空";
    /** 账号格式校验提示 */
    public static final String ACCOUNT_PATTERN_HINT = "账号需为 4-32 位字母、数字或下划线";
    /** 密码长度校验提示 */
    public static final String PASSWORD_SIZE_HINT = "密码长度需为 6-32 位";
    /** 昵称超长校验提示 */
    public static final String NICKNAME_TOO_LONG = "昵称过长";
    /** 收货地址 ID 非空校验提示（去除英文字段名） */
    public static final String ADDRESS_ID_REQUIRED = "收货地址不能为空";
    /** 商品列表非空校验提示 */
    public static final String PRODUCT_LIST_REQUIRED = "商品列表不能为空";
    /** 商品 ID 非空校验提示（去除英文字段名） */
    public static final String PRODUCT_ID_REQUIRED = "商品 ID 不能为空";
    /** 商品数量非空校验提示（去除英文字段名） */
    public static final String QUANTITY_REQUIRED = "商品数量不能为空";
    /** 代管目标用户非空校验提示（去除英文字段名） */
    public static final String OWNER_USER_ID_REQUIRED = "对方用户不能为空";
    /** 药箱条目 ID 非空校验提示（去除英文字段名） */
    public static final String USER_MEDICINE_ID_REQUIRED = "药品条目不能为空";
    /** 提醒频次非空校验提示（去除英文字段名） */
    public static final String FREQUENCY_REQUIRED = "服药次数不能为空";
    /** 提醒时间点非空校验提示（去除英文字段名） */
    public static final String TIMES_REQUIRED = "服药时间不能为空";
    /** 会话标题长度校验提示 */
    public static final String TITLE_MAX_40 = "标题最多 40 个字";
    /** 收件人非空校验提示 */
    public static final String RECEIVER_REQUIRED = "收件人不能为空";
    /** 手机号非空校验提示 */
    public static final String PHONE_REQUIRED = "手机号不能为空";
    /** 省市区非空校验提示 */
    public static final String REGION_REQUIRED = "省市区不能为空";
    /** 详细地址非空校验提示 */
    public static final String DETAIL_ADDRESS_REQUIRED = "详细地址不能为空";
    /** 提醒 ID 非空校验提示（去除英文字段名） */
    public static final String REMINDER_ID_REQUIRED = "提醒 ID 不能为空";
    /** 打卡日期非空校验提示（去除英文字段名） */
    public static final String DATE_REQUIRED = "日期不能为空";
}
