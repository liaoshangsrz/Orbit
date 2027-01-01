<script setup>
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { api, setUnauthorizedHandler } from './api'
import { applyTheme, getThemeMode, ui } from './ui'
import AuthView from './views/AuthView.vue'
import HomeView from './views/HomeView.vue'

const ready = ref(false)
const auth = ref({ setup: false, authed: false })
let mq = null

const handleMq = () => {
  if (getThemeMode() === 'system') applyTheme('system')
}

async function loadState() {
  try {
    auth.value = await api('auth/state')
  } catch (e) {
    auth.value = { setup: true, authed: false }
  }
  ready.value = true
}

function onUnauthorized() {
  if (auth.value.authed) {
    auth.value = { ...auth.value, authed: false }
  }
}

function onAuthed() {
  auth.value = { setup: true, authed: true }
}

function onLogout() {
  auth.value = { setup: true, authed: false }
}

onMounted(() => {
  applyTheme()
  mq = window.matchMedia('(prefers-color-scheme: dark)')
  mq.addEventListener('change', handleMq)
  setUnauthorizedHandler(onUnauthorized)
  loadState()
})

onBeforeUnmount(() => {
  if (mq) mq.removeEventListener('change', handleMq)
})
</script>

<template>
  <div v-if="!ready" class="boot"></div>
  <AuthView v-else-if="!auth.authed" :setup="!auth.setup" @authed="onAuthed" />
  <HomeView v-else @logout="onLogout" />
  <Transition name="toast">
    <div v-if="ui.toast" class="toast">{{ ui.toast }}</div>
  </Transition>
</template>

<style scoped>
.boot {
  min-height: 100vh;
  background: var(--bg);
}

.toast-enter-active,
.toast-leave-active {
  transition: opacity 0.2s ease, transform 0.2s ease;
}

.toast-enter-from,
.toast-leave-to {
  opacity: 0;
  transform: translate(-50%, 8px);
}
</style>