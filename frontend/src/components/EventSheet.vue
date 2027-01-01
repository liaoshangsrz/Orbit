<script setup>
import { computed, ref } from 'vue'
import { api } from '../api'
import { setLastCalendarId } from '../ui'
import Sheet from './Sheet.vue'
import CalendarChips from './CalendarChips.vue'
import DateField from './DateField.vue'

const props = defineProps({
  event: { type: Object, default: null },
  date: { type: Date, default: null },
  startTime: { type: Number, default: null },
  endTime: { type: Number, default: null },
  calendars: { type: Array, default: () => [] },
  defaultCalendarId: { type: Number, default: null }
})
const emit = defineEmits(['close', 'saved', 'deleted'])

const pad = (n) => String(n).padStart(2, '0')
const dayKey = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
const parseKey = (k) => {
  const [y, m, d] = k.split('-').map(Number)
  return new Date(y, m - 1, d)
}
const addDays = (d, n) => {
  const x = new Date(d)
  x.setDate(x.getDate() + n)
  return x
}
const toLocalInput = (ms) => {
  const d = new Date(ms)
  return `${dayKey(d)}T${pad(d.getHours())}:${pad(d.getMinutes())}`
}

const editing = computed(() => !!props.event)

const summary = ref(props.event?.summary || '')
const allDay = ref(props.event ? !!props.event.allDay : false)
const calId = ref(props.event?.calendarId ?? props.defaultCalendarId ?? props.calendars[0]?.id ?? null)
const startDT = ref('')
const endDT = ref('')
const startDate = ref('')
const endDate = ref('')
const location = ref(props.event?.location || '')
const description = ref(props.event?.description || '')
const error = ref('')
const saving = ref(false)
const deleting = ref(false)
const confirmDel = ref(false)
let confirmTimer = null

function init() {
  if (props.event) {
    const ev = props.event
    if (ev.allDay) {
      startDate.value = ev.allDayStart
      endDate.value = dayKey(addDays(parseKey(ev.allDayEnd), -1))
    } else {
      startDT.value = toLocalInput(ev.start)
      endDT.value = toLocalInput(ev.end)
    }
    return
  }
  if (props.startTime && props.endTime) {
    startDT.value = toLocalInput(props.startTime)
    endDT.value = toLocalInput(props.endTime)
    startDate.value = dayKey(new Date(props.startTime))
    endDate.value = dayKey(new Date(props.endTime - 1))
    return
  }
  const base = props.date ? new Date(props.date.getFullYear(), props.date.getMonth(), props.date.getDate())
    : new Date(new Date().getFullYear(), new Date().getMonth(), new Date().getDate())
  const now = new Date()
  let hour = 9
  if (base.getTime() === new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime()) {
    hour = now.getHours() + (now.getMinutes() > 0 ? 1 : 0)
    if (hour > 23) hour = 23
  }
  const s = new Date(base.getFullYear(), base.getMonth(), base.getDate(), hour, 0)
  const e = new Date(s.getTime() + 3600000)
  startDT.value = toLocalInput(s.getTime())
  endDT.value = toLocalInput(e.getTime())
  startDate.value = dayKey(base)
  endDate.value = dayKey(base)
}
init()

function toggleAllDay() {
  allDay.value = !allDay.value
  error.value = ''
  if (allDay.value) {
    const s = startDT.value ? new Date(startDT.value) : new Date()
    const e = endDT.value ? new Date(endDT.value) : new Date(s.getTime() + 3600000)
    startDate.value = dayKey(s)
    endDate.value = dayKey(new Date(Math.max(s.getTime(), e.getTime() - 1)))
  } else {
    const s = parseKey(startDate.value || dayKey(new Date()))
    const e = parseKey(endDate.value || startDate.value || dayKey(new Date()))
    startDT.value = `${dayKey(s)}T09:00`
    endDT.value = `${dayKey(e)}T10:00`
  }
}

async function save() {
  if (saving.value) return
  error.value = ''
  if (!summary.value.trim()) {
    error.value = '请输入日程标题'
    return
  }
  if (!calId.value) {
    error.value = '请选择日历'
    return
  }
  const payload = {
    calendarId: calId.value,
    summary: summary.value.trim(),
    location: location.value,
    description: description.value,
    allDay: allDay.value
  }
  if (allDay.value) {
    if (!startDate.value || !endDate.value) {
      error.value = '请选择日期'
      return
    }
    if (endDate.value < startDate.value) {
      error.value = '结束日期不能早于开始日期'
      return
    }
    payload.allDayStart = startDate.value
    payload.allDayEnd = dayKey(addDays(parseKey(endDate.value), 1))
  } else {
    if (!startDT.value || !endDT.value) {
      error.value = '请选择时间'
      return
    }
    const s = new Date(startDT.value).getTime()
    const e = new Date(endDT.value).getTime()
    if (!(e > s)) {
      error.value = '结束时间需晚于开始时间'
      return
    }
    payload.start = s
    payload.end = e
  }
  saving.value = true
  try {
    if (editing.value) {
      await api(`events/${props.event.eventId}`, { method: 'PUT', body: payload })
    } else {
      await api('events', { method: 'POST', body: payload })
    }
    setLastCalendarId(calId.value)
    emit('saved')
  } catch (e) {
    error.value = e.message || '保存失败'
  } finally {
    saving.value = false
  }
}

async function remove() {
  if (deleting.value) return
  if (!confirmDel.value) {
    confirmDel.value = true
    clearTimeout(confirmTimer)
    confirmTimer = setTimeout(() => {
      confirmDel.value = false
    }, 3000)
    return
  }
  deleting.value = true
  error.value = ''
  try {
    await api(`events/${props.event.eventId}`, { method: 'DELETE' })
    emit('deleted')
  } catch (e) {
    error.value = e.message || '删除失败'
    deleting.value = false
    confirmDel.value = false
  }
}
</script>

<template>
  <Sheet :title="editing ? '编辑日程' : '新建日程'" @close="emit('close')">
    <input class="title-input" v-model="summary" placeholder="标题" maxlength="120" autofocus />

    <div class="group">
      <div class="row">
        <span class="row-label">全天</span>
        <button class="switch" :class="{ on: allDay }" @click="toggleAllDay" aria-label="全天"></button>
      </div>
      <template v-if="allDay">
        <DateField label="开始" v-model="startDate" />
        <DateField label="结束" v-model="endDate" />
      </template>
      <template v-else>
        <DateField label="开始" v-model="startDT" with-time />
        <DateField label="结束" v-model="endDT" with-time />
      </template>
      <div class="row col">
        <span class="row-label">日历</span>
        <CalendarChips v-model="calId" :calendars="calendars" />
      </div>
    </div>

    <div class="group">
      <label class="row">
        <input class="row-input left" v-model="location" placeholder="地点" maxlength="200" />
      </label>
      <label class="row">
        <textarea class="row-input notes left" v-model="description" placeholder="备注" rows="2" maxlength="2000"></textarea>
      </label>
    </div>

    <div v-if="error" class="form-error">{{ error }}</div>
    <button class="btn-primary" :disabled="saving" @click="save">{{ saving ? '保存中…' : '保存' }}</button>
    <button v-if="editing" class="btn-ghost del-btn" :disabled="deleting" @click="remove">
      {{ confirmDel ? '再点一次确认删除' : '删除日程' }}
    </button>
  </Sheet>
</template>

<style scoped>
.title-input {
  width: 100%;
  border: none;
  background: transparent;
  font-size: 22px;
  font-weight: 700;
  letter-spacing: -0.02em;
  padding: 2px 2px 14px;
}

.title-input::placeholder {
  color: var(--muted);
  font-weight: 600;
}

.row.col {
  flex-direction: column;
  align-items: stretch;
  gap: 8px;
  padding: 12px 0;
}

.left {
  text-align: left;
}

.notes {
  resize: none;
  line-height: 1.45;
  padding: 8px 0;
  min-height: 60px;
}

.del-btn {
  width: 100%;
  height: 46px;
  margin-top: 10px;
  color: var(--red);
  background: var(--red-soft);
}
</style>