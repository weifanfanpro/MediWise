package com.mediwise.data.remote

/** 前端异常提示常量：集中管理网络、接口与页面兜底的错误文案，业务处不再直接写报错文本。 */
object ErrorMessageConstants {
    // 通用场景兜底
    const val OPERATION_FAILED = "操作失败，请稍后重试"
    const val LOAD_FAILED = "加载失败，请稍后重试"
    const val SAVE_FAILED = "保存失败，请稍后重试"
    const val DELETE_FAILED = "删除失败"
    const val ADD_FAILED = "添加失败"
    const val SUBMIT_FAILED = "提交失败"
    const val CHECKIN_FAILED = "打卡失败"
    const val BIND_FAILED = "绑定失败"
    const val UNBIND_FAILED = "解绑失败"
    const val REDEEM_FAILED = "兑换失败"
    const val RENAME_FAILED = "重命名失败"
    const val QUERY_FAILED = "查询失败"
    const val DISCARD_FAILED = "作废失败"
    const val WEB_VERIFY_FAILED = "联网复查失败"
    const val AVATAR_UPLOAD_FAILED = "头像上传失败"
    const val RECOGNIZE_FAILED_RETRY = "识别失败，请换更清晰的图片"

    // 具体业务动作兜底
    const val LOAD_ADDRESS_FAILED = "加载地址失败"
    const val LOAD_MEDICINE_BOX_FAILED = "加载药箱失败"
    const val ADD_TO_BOX_FAILED = "加入药箱失败"
    const val LOAD_CHAT_HISTORY_FAILED = "加载历史消息失败"
    const val LOAD_SESSIONS_FAILED = "加载会话失败"
    const val OPEN_SESSION_FAILED = "打开会话失败，请稍后重试"
    const val LOAD_SCAN_RESULT_FAILED = "加载识别结果失败"
    const val CHAT_REPLY_FAILED = "回复暂时失败，请稍后重试"

    // 登录态与参数兜底
    const val UNAUTHORIZED = "登录已过期，请重新登录"
    const val PARAM_CHECK_FAILED = "请检查填写内容是否正确"

    // 网络与 HTTP 状态提示
    const val NETWORK_TIMEOUT = "网络响应超时，请稍后重试"
    const val NETWORK_CONNECT_FAILED = "网络连接失败，请检查网络后重试"
    const val NETWORK_UNSTABLE = "网络连接不稳定，请稍后重试"
    const val NETWORK_EXCEPTION = "网络连接异常，请检查网络后重试"
    const val NETWORK_INTERRUPTED = "网络连接中断，请稍后重试"
    const val SERVER_BUSY = "服务繁忙，请稍后重试"
    const val HTTP_BAD_REQUEST = "请求内容有误，请检查后重试"
    const val HTTP_FORBIDDEN = "暂无权限执行此操作"
    const val HTTP_NOT_FOUND = "相关内容不存在或已删除"
    const val HTTP_CONFLICT = "数据已被更新，请刷新后重试"
    const val HTTP_PAYLOAD_TOO_LARGE = "文件过大，请压缩后重试"
    const val HTTP_TOO_MANY_REQUESTS = "操作太频繁，请稍后再试"
    const val HTTP_REQUEST_FAILED = "请求未完成，请稍后重试"

    // AI 流式错误提示
    const val AI_STREAM_INTERRUPTED = "回复生成中断，请稍后重试"
}
