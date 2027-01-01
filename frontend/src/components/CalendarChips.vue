<script setup>
import { computed, ref } from 'vue'

const props = defineProps({
  calendars: { type: Array, default: () => [] },
  modelValue: { type: Number, default: null }
})
const emit = defineEmits(['update:modelValue'])

const expanded = ref(false)
const LIMIT = 4
const shown = computed(() => (expanded.value ? props.calendars : props.calendars.slice(0, LIMIT)))
const more = computed(() => Math.max(0, props.calendars.length - LIMIT))

function pick(id) {
  emit('update:modelValue', id)
}
</script>

<template>
  <div class="cals">
    <button
      v-for="c in shown"
      :key="c.id"
      class="cal-chip"
      :class="{ on: modelValue === c.id }"
      @click="pick(c.id)"
    >
      <i :style="{ background: c.color }"></i>{{ c.name }}
    </button>
    <button v-if="more > 0" class="chip-toggle" @click="expanded = !expanded">
      {{ expanded ? '收起' : `更多 ${more}` }}
    </button>
  </div>
</template>

<style scoped>
.cals {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.chip-toggle {
  padding: 7px 12px;
  border-radius: 999px;
  font-size: 13px;
  font-weight: 600;
  color: var(--blue-deep);
}
</style>