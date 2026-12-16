import { reactive } from 'vue'

/**
 * 全局对话框状态：由 AppDialogHost 渲染，业务侧用 confirmDialog / alertDialog / toast。
 */
export const dialogState = reactive({
  open: false,
  mode: 'confirm', // confirm | alert
  tone: 'info', // info | warn | danger | success
  title: '',
  message: '',
  confirmText: '确定',
  cancelText: '取消',
  resolve: null
})

export const toastState = reactive({
  items: []
})

let toastSeq = 0

function openDialog(options) {
  return new Promise((resolve) => {
    // 叠层时关掉上一个未决确认，避免卡住
    if (dialogState.open && typeof dialogState.resolve === 'function') {
      dialogState.resolve(false)
    }
    dialogState.open = true
    dialogState.mode = options.mode || 'confirm'
    dialogState.tone = options.tone || 'info'
    dialogState.title = options.title || ''
    dialogState.message = options.message || ''
    dialogState.confirmText = options.confirmText || '确定'
    dialogState.cancelText = options.cancelText || '取消'
    dialogState.resolve = resolve
  })
}

export function closeDialog(result) {
  const resolve = dialogState.resolve
  dialogState.open = false
  dialogState.resolve = null
  if (typeof resolve === 'function') {
    resolve(result)
  }
}

/**
 * 系统确认框（替代 window.confirm）。
 * @returns {Promise<boolean>}
 */
export function confirmDialog(message, options = {}) {
  return openDialog({
    mode: 'confirm',
    tone: options.tone || 'warn',
    title: options.title || '请确认',
    message,
    confirmText: options.confirmText || '确定',
    cancelText: options.cancelText || '取消'
  })
}

/**
 * 系统提示框（替代 window.alert）。
 * @returns {Promise<void>}
 */
export async function alertDialog(message, options = {}) {
  await openDialog({
    mode: 'alert',
    tone: options.tone || 'info',
    title: options.title || '提示',
    message,
    confirmText: options.confirmText || '知道了'
  })
}

/**
 * 轻量 Toast，不打断操作。
 */
export function toast(message, options = {}) {
  const id = ++toastSeq
  const tone = options.tone || 'info'
  const duration = options.duration ?? 2800
  toastState.items.push({ id, message, tone })
  if (duration > 0) {
    setTimeout(() => dismissToast(id), duration)
  }
  return id
}

export function dismissToast(id) {
  const i = toastState.items.findIndex(t => t.id === id)
  if (i >= 0) toastState.items.splice(i, 1)
}
