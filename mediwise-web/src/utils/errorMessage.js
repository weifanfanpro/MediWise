/**
 * 管理端错误提示常量与统一清洗。
 *
 * 业务中文提示只有在简短且无技术特征（无异常类名、SQL、URL、IP、字段名等）时才直接展示；
 * 其余异常统一回落到调用方传入的 ERROR_MESSAGES 常量。
 */

export const ERROR_MESSAGES = Object.freeze({
  // 通用兜底
  OPERATION_FAILED: '操作失败，请稍后重试',
  LOAD_FAILED: '加载失败，请稍后重试',
  SAVE_FAILED: '保存失败，请稍后重试',
  DELETE_FAILED: '删除失败，请稍后重试',
  ADD_FAILED: '添加失败，请稍后重试',
  UPLOAD_FAILED: '上传失败，请稍后重试',
  REQUEST_FAILED: '请求未完成，请稍后重试',

  // 网络与 HTTP 状态
  NETWORK_ERROR: '网络连接失败，请检查网络后重试',
  NETWORK_TIMEOUT: '网络响应超时，请稍后重试',
  SERVER_BUSY: '服务繁忙，请稍后重试',
  UNAUTHORIZED: '登录已过期，请重新登录',
  FORBIDDEN: '暂无权限执行此操作',
  NOT_FOUND: '相关内容不存在或已删除',
  BAD_REQUEST: '请求内容有误，请检查后重试',
  RATE_LIMIT: '操作太频繁，请稍后再试',

  // 登录与管理操作
  LOGIN_FAILED: '登录失败，请检查账号和密码',
  IMAGE_UPLOAD_FAILED: '图片上传失败，请稍后重试',
  IMPORT_FAILED: '导入失败，请检查文件格式后重试',
  BATCH_IMPORT_FAILED: '批量导入失败，请稍后重试',
  DOWNLOAD_FAILED: '下载失败，请稍后重试',
  TEMPLATE_DOWNLOAD_FAILED: '模板下载失败，请稍后重试',

  // 知识库与业务模块
  STATUS_LOAD_FAILED: '状态拉取失败，请稍后重试',
  DOCS_LOAD_FAILED: '文档列表拉取失败，请稍后重试',
  POINTS_LIST_FAILED: '加载积分列表失败，请稍后重试',
  POINTS_LOGS_FAILED: '加载流水失败，请稍后重试',
  ADJUST_FAILED: '调整失败，请稍后重试',
  WORKFLOW_LOAD_FAILED: '加载工作流失败，请稍后重试'
})

const MEANINGLESS_DEFAULTS = new Set(['ok', 'null', 'undefined', '未知错误', '业务异常', '参数错误', '系统错误', '请求失败', '操作失败'])
const TECHNICAL_KEYWORDS = [
  'exception', 'sql', 'jdbc', 'mybatis', 'http://', 'https://', 'localhost',
  'stack', 'traceback', 'nullpointer', 'timeout of', 'network error', 'axios',
  'cors', 'failed to', 'connection', 'econn', 'json', 'is not a function',
  'cannot read', 'api key', 'apikey', 'nacos', 'yaml', 'mediwise.'
]
const IP_PATTERN = /\b\d{1,3}\.\d{1,3}\.\d{1,3}\.\d{1,3}(:\d+)?\b/
const CAMEL_CASE_FIELD = /\b[a-z]+[A-Z][A-Za-z0-9]*\b/
const LONG_ENGLISH_WORD = /[A-Za-z]{8,}/

/** 判断文案是否适合直接展示给用户。 */
export function isSafeErrorMessage(text) {
  if (typeof text !== 'string' || !text.trim()) return false
  const value = text.trim()
  if (value.length > 80 || value.includes('\n') || value.includes('\r')) return false
  if (value.includes('{') || value.includes('}') || value.includes('"')) return false
  if (MEANINGLESS_DEFAULTS.has(value.toLowerCase()) || MEANINGLESS_DEFAULTS.has(value)) return false
  if (!/[一-龥]/.test(value)) return false
  const lower = value.toLowerCase()
  if (TECHNICAL_KEYWORDS.some(keyword => lower.includes(keyword))) return false
  return !IP_PATTERN.test(value) && !CAMEL_CASE_FIELD.test(value) && !LONG_ENGLISH_WORD.test(value)
}

function statusFallbackMessage(status, fallback) {
  switch (status) {
    case 400: return isSafeErrorMessage(fallback) ? fallback : ERROR_MESSAGES.BAD_REQUEST
    case 401: return ERROR_MESSAGES.UNAUTHORIZED
    case 403: return ERROR_MESSAGES.FORBIDDEN
    case 404: return ERROR_MESSAGES.NOT_FOUND
    case 408: return ERROR_MESSAGES.NETWORK_TIMEOUT
    case 413: return ERROR_MESSAGES.UPLOAD_FAILED
    case 429: return ERROR_MESSAGES.RATE_LIMIT
    default:
      if (status >= 500 && status < 600) return ERROR_MESSAGES.SERVER_BUSY
      return isSafeErrorMessage(fallback) ? fallback : ERROR_MESSAGES.REQUEST_FAILED
  }
}

/**
 * 将 Error / AxiosError / 后端响应对象 / 字符串转换为安全的用户提示。
 * 已清洗过的中文提示会原样保留，因此可在 request.js 与各 catch 块中重复调用。
 */
export function toErrorMessage(error, fallback = ERROR_MESSAGES.OPERATION_FAILED) {
  const safeFallback = isSafeErrorMessage(fallback) ? fallback : ERROR_MESSAGES.OPERATION_FAILED

  if (typeof error === 'string') {
    return isSafeErrorMessage(error) ? error.trim() : safeFallback
  }

  const rawMessage = typeof error?.message === 'string' ? error.message : ''
  if (error?.code === 401 || error?.code === 1001 || error?.code === 1002) return ERROR_MESSAGES.UNAUTHORIZED

  if (error?.code === 'ECONNABORTED' || (rawMessage && /timeout of \d+ms/i.test(rawMessage))) {
    return ERROR_MESSAGES.NETWORK_TIMEOUT
  }
  if (rawMessage === 'Network Error' || error?.code === 'ERR_NETWORK') {
    return ERROR_MESSAGES.NETWORK_ERROR
  }

  const responseMessage = error?.response?.data?.message
  const candidate = typeof responseMessage === 'string' && responseMessage.trim() ? responseMessage : rawMessage
  const status = error?.response?.status ?? error?.status
  // 5xx 或网关错误即使返回中文 HTML/框架默认文案也不透传，统一显示服务繁忙
  if (!(typeof status === 'number' && status >= 500)) {
    if (isSafeErrorMessage(candidate)) return candidate.trim()
  }

  if (typeof status === 'number') return statusFallbackMessage(status, safeFallback)
  return safeFallback
}
