<template>
  <div class="mw-brand" :class="[`mw-brand--${size}`, { 'mw-brand--inverse': inverse }]">
    <span class="mw-brand__mark" aria-hidden="true">
      <svg viewBox="0 0 64 64" fill="none">
        <defs>
          <linearGradient :id="`${uid}-bg`" x1="8" y1="4" x2="56" y2="60" gradientUnits="userSpaceOnUse">
            <stop offset="0%" stop-color="#8FD3FE" />
            <stop offset="55%" stop-color="#389BFF" />
            <stop offset="100%" stop-color="#0D74F5" />
          </linearGradient>
          <linearGradient :id="`${uid}-wave`" x1="6" y1="30" x2="48" y2="62" gradientUnits="userSpaceOnUse">
            <stop offset="0%" stop-color="#228BFF" />
            <stop offset="100%" stop-color="#0066EE" />
          </linearGradient>
          <linearGradient :id="`${uid}-mint`" x1="30" y1="16" x2="48" y2="34" gradientUnits="userSpaceOnUse">
            <stop offset="0%" stop-color="#5CF2C8" />
            <stop offset="100%" stop-color="#2AD7B0" />
          </linearGradient>
          <clipPath :id="`${uid}-clip`">
            <rect width="64" height="64" rx="16" />
          </clipPath>
        </defs>
        <g :clip-path="`url(#${uid}-clip)`">
          <rect width="64" height="64" rx="16" :fill="`url(#${uid}-bg)`" />
          <path
            d="M-4 35C8 27 18 33 28 42C38 51 50 53 68 45V68H-4V35Z"
            :fill="`url(#${uid}-wave)`"
            opacity="0.92"
          />
          <path
            d="M16 10.5C16.7 15.2 18.8 17.3 23.5 18C18.8 18.7 16.7 20.8 16 25.5C15.3 20.8 13.2 18.7 8.5 18C13.2 17.3 15.3 15.2 16 10.5Z"
            fill="#0B7AF4"
            opacity="0.72"
          />
          <g transform="rotate(-45 34 33)">
            <rect x="13" y="21.5" width="42" height="23" rx="11.5" fill="#FFFFFF" />
            <path
              d="M34 21.5H43.5C49.85 21.5 55 26.65 55 33C55 39.35 49.85 44.5 43.5 44.5H34V21.5Z"
              :fill="`url(#${uid}-mint)`"
            />
            <path
              d="M24.5 21.5H34V44.5H24.5C18.15 44.5 13 39.35 13 33C13 26.65 18.15 21.5 24.5 21.5Z"
              fill="#FFFFFF"
            />
            <rect x="13" y="21.5" width="42" height="23" rx="11.5" fill="none" stroke="#FFFFFF" stroke-width="2.6" />
          </g>
        </g>
      </svg>
    </span>

    <span v-if="!iconOnly" class="mw-brand__wordmark">
      <span class="mw-brand__zh">智药助理</span>
      <span class="mw-brand__en">MediWise</span>
    </span>
  </div>
</template>

<script setup>
import { useId } from 'vue'

defineProps({
  size: {
    type: String,
    default: 'md',
    validator: (v) => ['sm', 'md', 'lg'].includes(v)
  },
  iconOnly: {
    type: Boolean,
    default: false
  },
  inverse: {
    type: Boolean,
    default: false
  }
})

// 为同页多处渲染生成唯一 gradient/clipPath id，避免 SVG defs 冲突
const uid = useId()
</script>

<style scoped>
.mw-brand {
  display: inline-flex;
  align-items: center;
  gap: 12px;
  user-select: none;
}

.mw-brand__mark {
  display: block;
  flex-shrink: 0;
  border-radius: 11px;
  box-shadow: 0 2px 8px rgba(13, 116, 245, 0.18);
}

.mw-brand__mark svg {
  display: block;
  width: 100%;
  height: 100%;
}

.mw-brand__wordmark {
  display: flex;
  flex-direction: column;
  line-height: 1.05;
}

.mw-brand__zh {
  font-family: 'Outfit', 'PingFang SC', 'Microsoft YaHei', sans-serif;
  font-weight: 700;
  letter-spacing: 0.02em;
  color: var(--text-heading);
}

.mw-brand__en {
  margin-top: 3px;
  font-family: 'Outfit', sans-serif;
  font-weight: 600;
  letter-spacing: 0.01em;
  color: var(--primary);
}

.mw-brand--inverse .mw-brand__zh {
  color: #ffffff;
}

.mw-brand--inverse .mw-brand__en {
  color: #8fd3fe;
}

/* Sizes */
.mw-brand--sm {
  gap: 10px;
}
.mw-brand--sm .mw-brand__mark {
  width: 34px;
  height: 34px;
  border-radius: 9px;
}
.mw-brand--sm .mw-brand__zh {
  font-size: 1.05rem;
}
.mw-brand--sm .mw-brand__en {
  font-size: 0.72rem;
}

.mw-brand--md .mw-brand__mark {
  width: 44px;
  height: 44px;
  border-radius: 11px;
}
.mw-brand--md .mw-brand__zh {
  font-size: 1.32rem;
}
.mw-brand--md .mw-brand__en {
  font-size: 0.82rem;
}

.mw-brand--lg {
  gap: 14px;
}
.mw-brand--lg .mw-brand__mark {
  width: 52px;
  height: 52px;
  border-radius: 13px;
}
.mw-brand--lg .mw-brand__zh {
  font-size: 1.56rem;
}
.mw-brand--lg .mw-brand__en {
  font-size: 0.92rem;
}
</style>
