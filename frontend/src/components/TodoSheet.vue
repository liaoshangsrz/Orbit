<script setup>
import { computed, ref } from 'vue'
import { api } from '../api'
import Sheet from './Sheet.vue'
import CalendarChips from './CalendarChips.vue'
import DateField from './DateField.vue'
import Icon from './Icon.vue'

const props = defineProps({
  todo: { type: Object, default: null },
  calendars: { type: Array, default: [] },
  defaultCalendarId: { type: Number, default: null },
  date: { type: Date, default: null },
  preset: { type: Object, default: null }
})
const emit = defineEmits(['close', 'saved', 'deleted'])

const pad = (n) => String(n).padStart(2, '0')
const dayKey = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
const todayKey = () => dayKey(new Date())

const editing = computed(() => !!props.todo)

const title = ref(props.todo?.title || '')
const notes = ref(props.todo?.notes || '')
const calId = ref(props.todo?.calendarId ?? props.defaultCalendarId ?? props.calendars[0]?.id ?? null)
const initDate = props.todo?.dueDate || props.preset?.dueDate || (props.date ? dayKey(props.date) : '')
const dateOn = ref(!!initDate)
const dueDate = ref(initDate)
const timeOn = ref(!!props.todo?.dueTime)
const dueTime = ref(props.todo?.dueTime || '09:00')
const priority = ref(props.todo?.priority ?? props.preset?.priority ?? 0)
const priorities = [
  { v: 0, label: '无' },
  { v: 1, label: '高' },
  { v: 5, label: '中' },
  { v: 9, label: '低' }
]
const priorityLabel = computed(() => priorities.find((p) => p.v === priority.value)?.label || '无')
const prioOpen = ref(false)
const locationOn = ref(!!props.todo?.location)
const location = ref(props.todo?.location || '')
const listOpen = ref(false)
const currentCal = computed(() => props.calendars.find((c) => c.id === calId.value))
const error = ref('')
const saving = ref(false)
const deleting = ref(false)
const confirmDel = ref(false)
let confirmTimer = null

function toggleDate() {
  dateOn.value = !dateOn.value
  if (dateOn.value) {
    if (!dueDate.value) dueDate.value = todayKey()
  } else {
    dueDate.value = ''
    timeOn.value = false
  }
}

function toggleTime() {
  timeOn.value = !timeOn.value
  if (timeOn.value) {
    if (!dateOn.value || !dueDate.value) {
      dateOn.value = true
      if (!dueDate.value) dueDate.value = todayKey()
    }
    if (!dueTime.value) dueTime.value = '09:00'
  }
}

async function save() {
  if (saving.value) return
  error.value = ''
  if (!title.value.trim()) {
    error.value = '请输入提醒标题'
    return
  }
  if (!calId.value) {
    error.value = '请选择提醒列表'
    return
  }
  const payload = {
    calendarId: calId.value,
    title: title.value.trim(),
    notes: notes.value,
    location: locationOn.value ? (location.value.trim() || null) : null,
    dueDate: dateOn.value && dueDate.value ? dueDate.value : null,
    dueTime: dateOn.value && dueDate.value && timeOn.value ? dueTime.value : null,
    priority: priority.value,
    done: editing.value ? !!props.todo.done : false
  }
  saving.value = true
  try {
    if (editing.value) {
      await api(`todos/${props.todo.id}`, { method: 'PUT', body: payload })
    } else {
      await api('todos', { method: 'POST', body: payload })
    }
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
    await api(`todos/${props.todo.id}`, { method: 'DELETE' })
    emit('deleted')
  } catch (e) {
    error.value = e.message || '删除失败'
    deleting.value = false
    confirmDel.value = false
  }
}
</script>

<template>
  <Sheet title="详细信息" ios @close="emit('close')">
    <template #actions>
      <button class="ios-check" :disabled="saving" @click="save" aria-label="保存">
        <Icon name="check" :size="18" />
      </button>
    </template>

    <div class="group rem-top">
      <input class="title-input" v-model="title" placeholder="标题" maxlength="120" autofocus />
      <textarea class="notes-input" v-model="notes" placeholder="备注" rows="2" maxlength="2000"></textarea>
    </div>

    <div class="rem-label">日期与时间</div>
    <div class="group rem-group">
      <div class="row rem-row">
        <span class="rem-icon"><Icon name="calendar" :size="19" /></span>
        <span class="row-label">日期</span>
        <button class="switch" :class="{ on: dateOn }" @click="toggleDate" aria-label="日期"></button>
      </div>
      <DateField v-if="dateOn" label="日期" v-model="dueDate" />
      <div class="row rem-row">
        <span class="rem-icon"><Icon name="clock" :size="19" /></span>
        <span class="row-label">时间</span>
        <button class="switch" :class="{ on: timeOn }" @click="toggleTime" aria-label="时间"></button>
      </div>
      <DateField v-if="dateOn && timeOn" label="时间" v-model="dueTime" time-only />
    </div>

    <div class="rem-label">组织</div>
    <div class="group rem-group">
      <button class="row rem-row rem-click" @click="listOpen = !listOpen">
        <span class="rem-icon rem-blue"><Icon name="todo" :size="15" /></span>
        <span class="row-label">列表</span>
        <span class="rem-val">{{ currentCal?.name || '选择列表' }}</span>
        <span class="rem-chev" :class="{ open: listOpen }"><Icon name="chevron-right" :size="16" /></span>
      </button>
      <div v-if="listOpen" class="row rem-expand">
        <CalendarChips v-model="calId" :calendars="calendars" />
      </div>
      <button class="row rem-row rem-click" @click="prioOpen = !prioOpen">
        <span class="rem-icon rem-bang">!</span>
        <span class="row-label">优先级</span>
        <span class="rem-val">{{ priorityLabel }}</span>
        <span class="rem-chev" :class="{ open: prioOpen }"><Icon name="chevron-right" :size="16" /></span>
      </button>
      <div v-if="prioOpen" class="row rem-expand prio-menu">
        <button
          v-for="p in priorities"
          :key="p.v"
          class="prio-opt"
          :class="{ on: priority === p.v }"
          @click="priority = p.v"
        >
          <span>{{ p.label }}</span>
          <Icon v-if="priority === p.v" name="check" :size="15" />
        </button>
      </div>
    </div>

    <div class="rem-label">地点与人物</div>
    <div class="group rem-group">
      <div class="row rem-row">
        <span class="rem-icon"><Icon name="pin" :size="18" /></span>
        <span class="row-label">位置</span>
        <button class="switch" :class="{ on: locationOn }" @click="locationOn = !locationOn" aria-label="位置"></button>
      </div>
      <label v-if="locationOn" class="row rem-row">
        <input class="row-input left rem-loc" v-model="location" placeholder="输入位置" maxlength="500" />
      </label>
    </div>

    <div v-if="error" class="form-error">{{ error }}</div>
    <button v-if="editing" class="btn-ghost del-btn" :disabled="deleting" @click="remove">
      {{ confirmDel ? '再点一次确认删除' : '删除提醒' }}
    </button>
  </Sheet>
</template>

<style scoped>
.group {
  background: var(--card);
  border-radius: 16px;
  padding: 0 14px;
  margin-bottom: 18px;
}

.rem-label {
  font-size: 13px;
  font-weight: 600;
  color: var(--muted);
  margin: 4px 6px 8px;
}

.rem-top {
  padding: 14px 16px 8px;
}

.title-input {
  width: 100%;
  border: none;
  background: transparent;
  font-size: 22px;
  font-weight: 700;
  letter-spacing: -0.02em;
  padding: 0 0 10px;
  color: var(--ink);
}

.title-input::placeholder {
  color: var(--muted);
  font-weight: 600;
}

.notes-input {
  width: 100%;
  border: none;
  background: transparent;
  resize: none;
  font-size: 15px;
  line-height: 1.4;
  color: var(--ink);
  padding: 0 0 6px;
  min-height: 24px;
}

.notes-input::placeholder {
  color: var(--muted);
}

.rem-group {
  padding: 0 14px;
}

.rem-row {
  min-height: 50px;
  gap: 12px;
}

.rem-row .row-label {
  flex: 1;
}

.rem-icon {
  width: 24px;
  height: 24px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: var(--muted);
  flex: none;
}

.rem-blue {
  width: 26px;
  height: 26px;
  border-radius: 50%;
  background: var(--blue);
  color: #fff;
}

.rem-bang {
  font-size: 18px;
  font-weight: 700;
  color: var(--muted);
}

.rem-click {
  width: 100%;
  text-align: left;
  cursor: pointer;
}

.rem-val {
  font-size: 15px;
  color: var(--muted);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 52%;
  text-align: right;
}

.rem-chev {
  display: inline-flex;
  color: var(--muted);
  opacity: 0.7;
  transition: transform 0.2s ease;
}

.rem-chev.open {
  transform: rotate(90deg);
}

.rem-expand {
  padding: 4px 0 12px;
  border-top: 1px solid var(--sep);
  border-bottom: 1px solid var(--sep);
}

.rem-prio {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: var(--muted);
}

.stepper {
  display: inline-flex;
  flex-direction: column;
  gap: 1px;
}

.stepper button {
  width: 22px;
  height: 16px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: var(--blue);
  opacity: 0.85;
}

.stepper button:first-child {
  transform: rotate(-90deg);
}

.stepper button:last-child {
  transform: rotate(90deg);
}

.stepper button:disabled {
  opacity: 0.2;
  cursor: default;
}

.prio-menu {
  display: flex;
  flex-direction: column;
  padding: 2px 0;
}

.prio-opt {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  min-height: 44px;
  padding: 0 4px;
  font-size: 15px;
  color: var(--ink);
  text-align: left;
  cursor: pointer;
}

.prio-opt.on {
  color: var(--blue);
  font-weight: 600;
}

.rem-loc {
  font-size: 15px;
  padding: 4px 0;
}

.left {
  text-align: left;
}

:deep(.df) {
  border-bottom: 1px solid var(--sep);
}

:deep(.df .row) {
  border-bottom: none;
}

:deep(.df-panel) {
  border-bottom: 1px solid var(--sep);
}

.del-btn {
  width: 100%;
  height: 46px;
  color: var(--red);
  background: var(--red-soft);
  margin-bottom: 8px;
}

.ios-check {
  width: 34px;
  height: 34px;
  border-radius: 50%;
  background: var(--blue);
  color: #fff;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  transition: transform 0.15s ease, opacity 0.15s ease;
}

.ios-check:active {
  transform: scale(0.92);
}

.ios-check:disabled {
  opacity: 0.55;
}
</style>
