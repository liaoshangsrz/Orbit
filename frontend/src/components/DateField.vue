<script setup>
import { computed, nextTick, ref, watch } from 'vue'
import Icon from './Icon.vue'

const props = defineProps({
  label: { type: String, required: true },
  modelValue: { type: String, default: '' },
  withTime: { type: Boolean, default: false },
  timeOnly: { type: Boolean, default: false }
})
const emit = defineEmits(['update:modelValue'])

const ITEM = 44
const pad = (n) => String(n).padStart(2, '0')
const keyOf = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
const parseKey = (k) => {
  const [y, m, d] = k.split('-').map(Number)
  return new Date(y, m - 1, d)
}

const dateKey = computed(() => (props.modelValue || '').slice(0, 10) || keyOf(new Date()))
const timeStr = computed(() => {
  const v = props.modelValue || ''
  return props.timeOnly ? v.slice(0, 5) : v.slice(11, 16)
})
const hour = computed(() => {
  const t = timeStr.value
  return t.length >= 5 ? Number(t.slice(0, 2)) : 9
})
const minute = computed(() => {
  const t = timeStr.value
  return t.length >= 5 ? Number(t.slice(3, 5)) : 0
})
const minIdx = computed(() => Math.max(0, Math.min(11, Math.round(minute.value / 5))))

const open = ref(false)
const viewY = ref(new Date().getFullYear())
const viewM = ref(new Date().getMonth())
const hourEl = ref(null)
const minEl = ref(null)
const activeHour = ref(hour.value)
const activeMin = ref(minIdx.value)

const weekdays = ['一', '二', '三', '四', '五', '六', '日']
const todayKeyStr = keyOf(new Date())

const cells = computed(() => {
  const first = new Date(viewY.value, viewM.value, 1)
  const lead = (first.getDay() + 6) % 7
  const daysIn = new Date(viewY.value, viewM.value + 1, 0).getDate()
  const out = []
  for (let i = 0; i < 42; i++) {
    const d = new Date(viewY.value, viewM.value, 1 - lead + i)
    out.push({
      key: keyOf(d),
      day: d.getDate(),
      inMonth: d.getMonth() === viewM.value && d.getFullYear() === viewY.value
    })
  }
  return out
})

const display = computed(() => {
  if (props.timeOnly) return props.modelValue ? props.modelValue.slice(0, 5) : '全天'
  if (!props.modelValue) return ''
  const d = parseKey(dateKey.value)
  const wk = '日一二三四五六'[d.getDay()]
  const sameYear = d.getFullYear() === new Date().getFullYear()
  let s = sameYear ? `${d.getMonth() + 1}月${d.getDate()}日` : `${d.getFullYear()}年${d.getMonth() + 1}月${d.getDate()}日`
  s += ` 周${wk}`
  if (props.withTime) s += ` ${pad(hour.value)}:${pad(minute.value)}`
  return s
})

function emitDateTime(h, mIdx, dk) {
  if (props.timeOnly) emit('update:modelValue', `${pad(h)}:${pad(mIdx * 5)}`)
  else if (props.withTime) emit('update:modelValue', `${dk}T${pad(h)}:${pad(mIdx * 5)}`)
  else emit('update:modelValue', dk)
}

function toggle() {
  open.value = !open.value
  if (open.value) {
    const d = parseKey(dateKey.value)
    viewY.value = d.getFullYear()
    viewM.value = d.getMonth()
    activeHour.value = hour.value
    activeMin.value = minIdx.value
    nextTick(scrollWheels)
  }
}

function scrollWheels() {
  if (hourEl.value) hourEl.value.scrollTop = activeHour.value * ITEM
  if (minEl.value) minEl.value.scrollTop = activeMin.value * ITEM
}

function shiftMonth(n) {
  const d = new Date(viewY.value, viewM.value + n, 1)
  viewY.value = d.getFullYear()
  viewM.value = d.getMonth()
}

function goToday() {
  const n = new Date()
  viewY.value = n.getFullYear()
  viewM.value = n.getMonth()
}

function pickDay(key) {
  emitDateTime(activeHour.value, activeMin.value, key)
}

let hourTimer = null
function onHourScroll() {
  clearTimeout(hourTimer)
  hourTimer = setTimeout(() => {
    if (!hourEl.value) return
    const v = Math.max(0, Math.min(23, Math.round(hourEl.value.scrollTop / ITEM)))
    if (v !== activeHour.value) {
      activeHour.value = v
      emitDateTime(v, activeMin.value, dateKey.value)
    }
  }, 90)
}

let minTimer = null
function onMinScroll() {
  clearTimeout(minTimer)
  minTimer = setTimeout(() => {
    if (!minEl.value) return
    const v = Math.max(0, Math.min(11, Math.round(minEl.value.scrollTop / ITEM)))
    if (v !== activeMin.value) {
      activeMin.value = v
      emitDateTime(activeHour.value, v, dateKey.value)
    }
  }, 90)
}

watch(() => props.modelValue, () => {
  if (!open.value) return
  const h = hour.value
  const m = minIdx.value
  if (h !== activeHour.value || m !== activeMin.value) {
    activeHour.value = h
    activeMin.value = m
    nextTick(scrollWheels)
  }
})
</script>

<template>
  <div class="df" :class="{ open }">
    <button type="button" class="row df-row" @click="toggle">
      <span class="row-label">{{ label }}</span>
      <span class="df-val">{{ display }}</span>
    </button>

    <div v-if="open" class="df-panel">
      <template v-if="!timeOnly">
      <div class="df-head">
        <button type="button" class="df-nav" @click="shiftMonth(-1)" aria-label="上个月">
          <Icon name="chevron-left" :size="16" />
        </button>
        <button type="button" class="df-title" @click="goToday">{{ viewY }}年{{ viewM + 1 }}月</button>
        <button type="button" class="df-nav" @click="shiftMonth(1)" aria-label="下个月">
          <Icon name="chevron-right" :size="16" />
        </button>
      </div>

      <div class="df-week">
        <span v-for="w in weekdays" :key="w">{{ w }}</span>
      </div>

      <div class="df-grid">
        <button
          v-for="c in cells"
          :key="c.key"
          type="button"
          class="df-day"
          :class="{ out: !c.inMonth, sel: c.key === dateKey, today: c.key === todayKeyStr && c.key !== dateKey }"
          :aria-label="c.key"
          @click="pickDay(c.key)"
        >{{ c.day }}</button>
      </div>

      </template>

      <div v-if="withTime || timeOnly" class="df-time" :class="{ only: timeOnly }">
        <span v-if="!timeOnly" class="df-time-label">时间</span>
        <div class="wheels">
          <div class="wheel-wrap">
            <div class="band"></div>
            <div class="wheel" ref="hourEl" @scroll="onHourScroll">
              <div v-for="h in 24" :key="h" class="wi" :class="{ on: h - 1 === activeHour }">{{ pad(h - 1) }}</div>
            </div>
          </div>
          <span class="colon">:</span>
          <div class="wheel-wrap">
            <div class="band"></div>
            <div class="wheel" ref="minEl" @scroll="onMinScroll">
              <div v-for="m in 12" :key="m" class="wi" :class="{ on: m - 1 === activeMin }">{{ pad((m - 1) * 5) }}</div>
            </div>
          </div>
        </div>
      </div>
      <button
        v-if="timeOnly && modelValue"
        type="button"
        class="df-clear"
        @click="emit('update:modelValue', '')"
      >设为全天</button>
    </div>
  </div>
</template>

<style scoped>
.df {
  border-bottom: 1px solid var(--sep);
}

.df:last-child {
  border-bottom: none;
}

.df-row {
  border-bottom: none;
  width: 100%;
  text-align: left;
}

.df-val {
  font-size: 15px;
  color: var(--ink);
  text-align: right;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.df.open .df-val {
  color: var(--blue-deep);
  font-weight: 600;
}

.df-panel {
  padding: 2px 0 12px;
}

.df-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 0 6px;
}

.df-nav {
  width: 32px;
  height: 32px;
  border-radius: 50%;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: var(--ink2);
}

.df-nav:active {
  background: var(--card);
}

.df-title {
  font-size: 15px;
  font-weight: 700;
  letter-spacing: -0.01em;
  color: var(--ink);
  padding: 4px 10px;
  border-radius: 999px;
}

.df-week {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  margin-bottom: 2px;
}

.df-week span {
  text-align: center;
  font-size: 11px;
  font-weight: 600;
  color: var(--muted);
  padding: 4px 0;
}

.df-grid {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  row-gap: 2px;
}

.df-day {
  width: 36px;
  height: 36px;
  margin: 0 auto;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  font-size: 14px;
  font-variant-numeric: tabular-nums;
  color: var(--ink);
  transition: background 0.15s ease, color 0.15s ease;
}

.df-day:hover {
  background: var(--card);
}

.df-day.out {
  color: var(--muted);
  opacity: 0.55;
}

.df-day.today {
  color: var(--blue-deep);
  font-weight: 700;
}

.df-day.sel {
  background: var(--blue);
  color: #fff;
  font-weight: 700;
  opacity: 1;
}

.df-time {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 10px;
  padding-top: 12px;
  border-top: 1px solid var(--sep);
}

.df-time.only {
  justify-content: center;
  margin-top: 0;
  padding-top: 2px;
  border-top: none;
}

.df-clear {
  display: block;
  margin: 10px auto 0;
  padding: 6px 14px;
  border-radius: 999px;
  font-size: 13px;
  font-weight: 600;
  color: var(--blue-deep);
  background: var(--blue-soft);
}

.df-time-label {
  font-size: 14px;
  color: var(--ink2);
  padding-left: 4px;
}

.wheels {
  display: flex;
  align-items: center;
  gap: 2px;
}

.colon {
  font-size: 16px;
  font-weight: 700;
  color: var(--muted);
  margin: 0 2px;
}

.wheel-wrap {
  position: relative;
  width: 58px;
  height: 132px;
  border-radius: 12px;
  background: var(--card);
  overflow: hidden;
}

.band {
  position: absolute;
  left: 4px;
  right: 4px;
  top: 44px;
  height: 44px;
  border-radius: 9px;
  background: var(--blue-soft);
  pointer-events: none;
  z-index: 0;
}

.wheel {
  position: relative;
  z-index: 1;
  height: 100%;
  overflow-y: auto;
  scroll-snap-type: y mandatory;
  padding: 44px 0;
  scrollbar-width: none;
  -webkit-mask-image: linear-gradient(to bottom, transparent, #000 42%, #000 58%, transparent);
  mask-image: linear-gradient(to bottom, transparent, #000 42%, #000 58%, transparent);
}

.wheel::-webkit-scrollbar {
  display: none;
}

.wi {
  height: 44px;
  display: flex;
  align-items: center;
  justify-content: center;
  scroll-snap-align: center;
  font-size: 16px;
  font-variant-numeric: tabular-nums;
  color: var(--muted);
  transition: color 0.15s ease;
}

.wi.on {
  color: var(--blue-deep);
  font-weight: 700;
}
</style>