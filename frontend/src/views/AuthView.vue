<script setup>
import { ref } from 'vue'
import { api } from '../api'
import Icon from '../components/Icon.vue'

const props = defineProps({
  setup: { type: Boolean, default: false }
})
const emit = defineEmits(['authed'])

const password = ref('')
const loading = ref(false)
const error = ref('')

async function submit() {
  if (loading.value) return
  error.value = ''
  if (!password.value) {
    error.value = props.setup ? '请设置访问密码' : '请输入访问密码'
    return
  }
  if (props.setup && password.value.trim().length < 6) {
    error.value = '访问密码至少 6 位'
    return
  }
  loading.value = true
  try {
    await api(props.setup ? 'auth/setup' : 'auth/login', { method: 'POST', body: { password: password.value } })
    emit('authed')
  } catch (e) {
    error.value = e.message || '操作失败'
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="auth-wrap">
    <form class="auth-card card" @submit.prevent="submit">
      <div class="mark">
        <Icon name="calendar" :size="25" />
      </div>
      <h1>Orbit</h1>
      <input
        class="auth-input"
        v-model="password"
        type="password"
        :placeholder="props.setup ? '设置访问密码' : '访问密码'"
        :autocomplete="props.setup ? 'new-password' : 'current-password'"
      />
      <div v-if="error" class="form-error auth-error">{{ error }}</div>
      <button class="btn-primary" type="submit" :disabled="loading">
        {{ loading ? '请稍候…' : props.setup ? '设置并进入' : '进入' }}
      </button>
    </form>
  </div>
</template>

<style scoped>
.auth-wrap {
  min-height: 100vh;
  min-height: 100dvh;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
}

.auth-card {
  width: 380px;
  max-width: 100%;
  padding: 34px 28px 28px;
  display: flex;
  flex-direction: column;
  align-items: center;
}

.mark {
  width: 58px;
  height: 58px;
  border-radius: 50%;
  background: var(--blue-soft);
  color: var(--blue);
  display: flex;
  align-items: center;
  justify-content: center;
}

h1 {
  font-size: 24px;
  font-weight: 700;
  letter-spacing: -0.02em;
  margin: 14px 0 22px;
}

.auth-input {
  width: 100%;
  height: 50px;
  border-radius: 16px;
  background: var(--fill);
  border: none;
  text-align: center;
  font-size: 15px;
  padding: 0 16px;
  margin-bottom: 14px;
}

.auth-error {
  align-self: flex-start;
  margin: -4px 2px 10px;
}
</style>