import { computed, nextTick, ref } from 'vue'

export const THEME_STORAGE_KEY = 'admin_theme_preference'
export const THEME_OPTIONS = ['light', 'dark', 'system']

const preference = ref('light')
const systemPrefersDark = ref(false)
const resolvedTheme = computed(() =>
  preference.value === 'system' ? (systemPrefersDark.value ? 'dark' : 'light') : preference.value
)
const isDark = computed(() => resolvedTheme.value === 'dark')

let mediaQuery = null
let initialized = false
let activeTransition = null

function readStoredPreference() {
  try {
    const stored = localStorage.getItem(THEME_STORAGE_KEY)
    if (THEME_OPTIONS.includes(stored)) return stored
  } catch {
    // localStorage 不可用时回退默认浅色
  }
  return 'light'
}

function applyToDocument(theme) {
  const root = document.documentElement
  root.dataset.theme = theme
  root.style.colorScheme = theme
  const metaThemeColor = document.querySelector('meta[name="theme-color"]')
  if (metaThemeColor) metaThemeColor.setAttribute('content', theme === 'dark' ? '#0F1824' : '#F5F8FC')
}

export function initTheme() {
  if (initialized || typeof window === 'undefined') return
  initialized = true
  preference.value = readStoredPreference()
  mediaQuery = window.matchMedia('(prefers-color-scheme: dark)')
  systemPrefersDark.value = mediaQuery.matches
  applyToDocument(resolvedTheme.value)
  mediaQuery.addEventListener('change', (e) => {
    systemPrefersDark.value = e.matches
    if (preference.value === 'system') {
      applyToDocument(resolvedTheme.value)
    }
  })
}

function getOriginFromEvent(event) {
  const el = event?.currentTarget instanceof Element ? event.currentTarget : null
  if (el) {
    const rect = el.getBoundingClientRect()
    if (rect.width || rect.height) {
      return { x: rect.left + rect.width / 2, y: rect.top + rect.height / 2 }
    }
  }
  if (event && typeof event.clientX === 'number' && (event.clientX || event.clientY)) {
    return { x: event.clientX, y: event.clientY }
  }
  return { x: window.innerWidth - 80, y: 32 }
}

export async function setTheme(next, event) {
  if (!THEME_OPTIONS.includes(next) || preference.value === next) return

  const origin = event ? getOriginFromEvent(event) : { x: window.innerWidth - 80, y: 32 }
  const prefersReducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches
  const canAnimate = typeof document.startViewTransition === 'function' && !prefersReducedMotion

  const applyPreference = async () => {
    preference.value = next
    try {
      localStorage.setItem(THEME_STORAGE_KEY, next)
    } catch {
      // 忽略存储失败，保持当前会话内生效
    }
    applyToDocument(resolvedTheme.value)
    await nextTick()
  }

  if (!canAnimate) {
    await applyPreference()
    return
  }

  if (activeTransition) activeTransition.skipTransition()

  const commitTheme = applyPreference

  const transition = document.startViewTransition(commitTheme)
  activeTransition = transition

  transition.ready
    .then(() => {
      const maxRadius = Math.ceil(
        Math.hypot(
          Math.max(origin.x, window.innerWidth - origin.x),
          Math.max(origin.y, window.innerHeight - origin.y)
        )
      )
      document.documentElement.animate(
        [
          { clipPath: `circle(0px at ${origin.x}px ${origin.y}px)` },
          { clipPath: `circle(${maxRadius}px at ${origin.x}px ${origin.y}px)` }
        ],
        {
          duration: 560,
          easing: 'cubic-bezier(0.22, 1, 0.36, 1)',
          pseudoElement: '::view-transition-new(root)'
        }
      )
    })
    .catch(() => {})

  try {
    await transition.finished
  } catch {
    // skipTransition 中断时忽略
  } finally {
    if (activeTransition === transition) activeTransition = null
  }
}

export function useTheme() {
  return {
    preference,
    resolvedTheme,
    isDark,
    setTheme
  }
}
