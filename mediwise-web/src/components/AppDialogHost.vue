<template>
  <!-- 确认 / 提示 -->
  <Teleport to="body">
    <transition name="modal">
      <div
        v-if="dialogState.open"
        class="modal-overlay dialog-overlay"
        @click.self="onOverlay"
        @keydown.esc.prevent="onCancel"
      >
        <div class="modal dialog-card" :class="'tone-' + dialogState.tone" role="dialog" aria-modal="true">
          <div class="dialog-body">
            <div class="dialog-icon" aria-hidden="true">
              <svg v-if="dialogState.tone === 'danger'" viewBox="0 0 24 24" fill="none">
                <circle cx="12" cy="12" r="10" stroke="currentColor" stroke-width="1.6"/>
                <path d="M12 7v6M12 16.5h.01" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/>
              </svg>
              <svg v-else-if="dialogState.tone === 'warn'" viewBox="0 0 24 24" fill="none">
                <path d="M12 3.5L21.5 20H2.5L12 3.5Z" stroke="currentColor" stroke-width="1.6" stroke-linejoin="round"/>
                <path d="M12 10v4.5M12 17.5h.01" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/>
              </svg>
              <svg v-else-if="dialogState.tone === 'success'" viewBox="0 0 24 24" fill="none">
                <circle cx="12" cy="12" r="10" stroke="currentColor" stroke-width="1.6"/>
                <path d="M8 12.5l2.5 2.5L16 9.5" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"/>
              </svg>
              <svg v-else viewBox="0 0 24 24" fill="none">
                <circle cx="12" cy="12" r="10" stroke="currentColor" stroke-width="1.6"/>
                <path d="M12 11v6M12 8h.01" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/>
              </svg>
            </div>
            <div class="dialog-copy">
              <h3 class="dialog-title">{{ dialogState.title }}</h3>
              <p class="dialog-message">{{ dialogState.message }}</p>
            </div>
          </div>
          <div class="dialog-footer">
            <button
              v-if="dialogState.mode === 'confirm'"
              type="button"
              class="btn btn-ghost"
              @click="onCancel"
            >{{ dialogState.cancelText }}</button>
            <button
              type="button"
              class="btn"
              :class="confirmBtnClass"
              autofocus
              @click="onConfirm"
            >{{ dialogState.confirmText }}</button>
          </div>
        </div>
      </div>
    </transition>
  </Teleport>

  <!-- Toast -->
  <Teleport to="body">
    <div class="toast-stack" aria-live="polite">
      <transition-group name="toast">
        <div
          v-for="t in toastState.items"
          :key="t.id"
          class="toast-item"
          :class="'tone-' + t.tone"
          @click="dismissToast(t.id)"
        >
          <span class="toast-dot" aria-hidden="true" />
          <span class="toast-text">{{ t.message }}</span>
        </div>
      </transition-group>
    </div>
  </Teleport>
</template>

<script setup>
import { computed } from 'vue'
import { dialogState, toastState, closeDialog, dismissToast } from '../utils/dialog'

const confirmBtnClass = computed(() => {
  if (dialogState.tone === 'danger') return 'btn-danger'
  if (dialogState.tone === 'success') return 'btn-primary'
  return 'btn-primary'
})

function onConfirm() {
  closeDialog(true)
}

function onCancel() {
  closeDialog(false)
}

function onOverlay() {
  // 确认框点遮罩视为取消；纯提示不关，避免误触
  if (dialogState.mode === 'confirm') onCancel()
}
</script>

<style scoped>
.dialog-overlay { z-index: 1200; }
.dialog-card {
  width: 420px;
  padding: 0;
  overflow: hidden;
  background:
    linear-gradient(180deg, rgba(255, 255, 255, 0.96), #fff 40%),
    radial-gradient(120% 80% at 0% 0%, rgba(47, 127, 209, 0.08), transparent 55%);
}
.dialog-card.tone-danger {
  background:
    linear-gradient(180deg, rgba(255, 255, 255, 0.96), #fff 42%),
    radial-gradient(120% 80% at 0% 0%, rgba(224, 69, 69, 0.1), transparent 55%);
}
.dialog-card.tone-warn {
  background:
    linear-gradient(180deg, rgba(255, 255, 255, 0.96), #fff 42%),
    radial-gradient(120% 80% at 0% 0%, rgba(217, 146, 47, 0.12), transparent 55%);
}
.dialog-card.tone-success {
  background:
    linear-gradient(180deg, rgba(255, 255, 255, 0.96), #fff 42%),
    radial-gradient(120% 80% at 0% 0%, rgba(31, 168, 154, 0.12), transparent 55%);
}

.dialog-body {
  display: flex;
  gap: 14px;
  padding: 24px 24px 8px;
  align-items: flex-start;
}
.dialog-icon {
  width: 42px;
  height: 42px;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  color: var(--primary-dark);
  background: var(--primary-ghost);
  box-shadow: inset 0 0 0 1px rgba(47, 127, 209, 0.12);
}
.dialog-icon svg { width: 22px; height: 22px; }
.tone-danger .dialog-icon {
  color: #C03535;
  background: rgba(224, 69, 69, 0.1);
  box-shadow: inset 0 0 0 1px rgba(224, 69, 69, 0.14);
}
.tone-warn .dialog-icon {
  color: #B36F14;
  background: var(--accent-amber-soft);
  box-shadow: inset 0 0 0 1px rgba(217, 146, 47, 0.18);
}
.tone-success .dialog-icon {
  color: #0F7A6E;
  background: var(--accent-soft);
  box-shadow: inset 0 0 0 1px rgba(31, 168, 154, 0.16);
}

.dialog-copy { min-width: 0; padding-top: 2px; }
.dialog-title {
  margin: 0 0 6px;
  font-size: 1.02rem;
  font-weight: 650;
  color: var(--text-primary);
  letter-spacing: -0.01em;
}
.dialog-message {
  margin: 0;
  font-size: 0.9rem;
  line-height: 1.55;
  color: var(--text-secondary);
  white-space: pre-wrap;
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  padding: 18px 22px 20px;
}
.btn-danger {
  background: #E04545;
  color: #fff;
  border: none;
}
.btn-danger:hover:not(:disabled) {
  background: #C03535;
  box-shadow: 0 6px 16px rgba(224, 69, 69, 0.28);
}

.toast-stack {
  position: fixed;
  top: 20px;
  left: 50%;
  transform: translateX(-50%);
  z-index: 1300;
  display: flex;
  flex-direction: column;
  gap: 10px;
  pointer-events: none;
  width: min(420px, calc(100vw - 32px));
}
.toast-item {
  pointer-events: auto;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 16px;
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.96);
  border: 1px solid var(--border-light);
  box-shadow: var(--shadow-xl);
  backdrop-filter: blur(8px);
  cursor: pointer;
}
.toast-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex-shrink: 0;
  background: var(--primary);
}
.toast-item.tone-success .toast-dot { background: var(--accent); }
.toast-item.tone-danger .toast-dot { background: #E04545; }
.toast-item.tone-warn .toast-dot { background: var(--accent-amber); }
.toast-text {
  font-size: 0.88rem;
  color: var(--text-primary);
  line-height: 1.4;
}

.toast-enter-active { transition: all 0.24s var(--ease-out); }
.toast-leave-active { transition: all 0.18s var(--ease-out); }
.toast-enter-from { opacity: 0; transform: translateY(-8px); }
.toast-leave-to { opacity: 0; transform: translateY(-6px); }
</style>
