import axios from 'axios'
import { ERROR_MESSAGES, toErrorMessage } from './errorMessage'

const service = axios.create({
  baseURL: import.meta.env.VITE_APP_API_BASE || '/api',
  timeout: 15000
})

service.interceptors.request.use(
  (config) => {
    const token = localStorage.getItem('admin_token')
    if (token) {
      config.headers.Authorization = `Bearer ${token}`
    }
    return config
  },
  (error) => Promise.reject(error)
)

service.interceptors.response.use(
  (response) => {
    const res = response.data
    if (res.code !== 0) {
      const err = new Error(toErrorMessage({ code: res.code, message: res.message }, ERROR_MESSAGES.OPERATION_FAILED))
      err.code = res.code
      err.isBusinessError = true
      return Promise.reject(err)
    }
    return res.data
  },
  (error) => {
    if (error.response && error.response.status === 401) {
      localStorage.removeItem('admin_token')
      localStorage.removeItem('admin_user')
      window.location.href = '/login'
    }
    const err = new Error(toErrorMessage(error, ERROR_MESSAGES.REQUEST_FAILED))
    err.status = error?.response?.status
    err.code = error?.code
    err.cause = error
    return Promise.reject(err)
  }
)

export function get(url, params, config = {}) {
  return service.get(url, { params, ...config })
}

export function post(url, data, config = {}) {
  return service.post(url, data, config)
}

export function put(url, data) {
  return service.put(url, data)
}

export function del(url, params, config = {}) {
  return service.delete(url, { params, ...config })
}

/** multipart 上传（Excel 等）。 */
export function upload(url, formData, config = {}) {
  return service.post(url, formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 120000,
    ...config
  })
}

/** 带鉴权下载附件（模板等非 R 包装响应）。 */
export async function download(url, filename) {
  const token = localStorage.getItem('admin_token')
  const base = import.meta.env.VITE_APP_API_BASE || '/api'
  const res = await fetch(`${base}${url}`, {
    headers: token ? { Authorization: `Bearer ${token}` } : {}
  })
  if (!res.ok) {
    throw new Error(toErrorMessage({ status: res.status }, ERROR_MESSAGES.DOWNLOAD_FAILED))
  }
  const blob = await res.blob()
  const a = document.createElement('a')
  a.href = URL.createObjectURL(blob)
  a.download = filename || 'download'
  a.click()
  URL.revokeObjectURL(a.href)
}

export default service
