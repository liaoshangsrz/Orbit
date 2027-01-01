<script setup>
import { onMounted, onBeforeUnmount } from 'vue'
import Icon from './Icon.vue'

defineProps({
  title: { type: String, default: '' },
  back: { type: Boolean, default: false },
  ios: { type: Boolean, default: false }
})

const emit = defineEmits(['close', 'back'])

function onKey(e) {
  if (e.key === 'Escape') emit('close')
}

onMounted(() => {
  document.addEventListener('keydown', onKey)
  document.body.style.overflow = 'hidden'
})

onBeforeUnmount(() => {
  document.removeEventListener('keydown', onKey)
  document.body.style.overflow = ''
})
</script>

<template>
  <Teleport to="body">
    <Transition name="sheet" appear>
      <div class="sheet-overlay" @click.self="emit('close')">
        <div class="sheet-card" :class="{ ios }" role="dialog" aria-modal="true">
          <div class="sheet-grabber"></div>
          <header v-if="ios" class="sheet-head ios">
            <button class="sheet-close ios-x" @click="emit('close')" aria-label="关闭">
              <Icon name="close" :size="15" />
            </button>
            <span class="sheet-title">{{ title }}</span>
            <div class="sheet-ios-actions"><slot name="actions" /></div>
          </header>
          <header v-else class="sheet-head">
            <div class="sheet-head-left">
              <button v-if="back" class="sheet-back" @click="emit('back')" aria-label="返回">
                <Icon name="chevron-left" :size="18" />
              </button>
              <span class="sheet-title">{{ title }}</span>
            </div>
            <button class="sheet-close" @click="emit('close')" aria-label="关闭">
              <Icon name="close" :size="17" />
            </button>
          </header>
          <slot />
        </div>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.sheet-card.ios {
  background: var(--bg);
  padding-top: 12px;
}

.sheet-head.ios {
  display: grid;
  grid-template-columns: 36px 1fr 36px;
  align-items: center;
  margin-bottom: 16px;
}

.sheet-head.ios .sheet-title {
  text-align: center;
  font-size: 17px;
  font-weight: 650;
}

.sheet-close.ios-x {
  width: 34px;
  height: 34px;
  background: var(--card);
  box-shadow: 0 1px 5px rgba(0, 0, 0, 0.1);
}

.sheet-ios-actions {
  display: flex;
  justify-content: flex-end;
}

.sheet-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 14px;
}

.sheet-head-left {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.sheet-back {
  width: 32px;
  height: 32px;
  border-radius: 50%;
  background: var(--fill);
  color: var(--ink2);
  display: flex;
  align-items: center;
  justify-content: center;
  flex: none;
  margin-left: -4px;
}

.sheet-title {
  font-size: 16px;
  font-weight: 650;
  letter-spacing: -0.01em;
}

.sheet-close {
  width: 32px;
  height: 32px;
  border-radius: 50%;
  background: var(--fill);
  color: var(--ink2);
  display: flex;
  align-items: center;
  justify-content: center;
  flex: none;
  transition: transform 0.15s ease;
}

.sheet-close:active {
  transform: scale(0.92);
}
</style>