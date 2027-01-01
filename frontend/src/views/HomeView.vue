<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { api } from '../api'
import { toast, prefs, pickDefaultCalendar } from '../ui'
import Icon from '../components/Icon.vue'
import EventSheet from '../components/EventSheet.vue'
import SettingsSheet from '../components/SettingsSheet.vue'
import DayView from '../components/DayView.vue'
import YearView from '../components/YearView.vue'
import TodoView from '../components/TodoView.vue'
import TodoSheet from '../components/TodoSheet.vue'

const emit = defineEmits(['logout'])

function pad(n) {
  return String(n).padStart(2, '0')
}
function startOfDay(d) {
  return new Date(d.getFullYear(), d.getMonth(), d.getDate())
}
function firstOfMonth(d) {
  return new Date(d.getFullYear(), d.getMonth(), 1)
}
function addDays(d, n) {
  const x = new Date(d)
  x.setDate(x.getDate() + n)
  return x
}
function dayKey(d) {
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}
function parseKey(k) {
  const [y, m, d] = k.split('-').map(Number)
  return new Date(y, m - 1, d)
}
function mondayOf(d) {
  const x = startOfDay(d)
  return addDays(x, -((x.getDay() + 6) % 7))
}

const status = ref({ connected: false, syncing: false, calendars: [], todoCalendars: [] })
const events = ref([])
const yearEvents = ref([])
const todos = ref([])
const cursor = ref(firstOfMonth(new Date()))
const selected = ref(startOfDay(new Date()))
const settingsOpen = ref(false)
const eventSheet = ref(null)
const todoSheet = ref(null)
const savedView = localStorage.getItem('dash.view')
const mode = ref(['calendar', 'todo'].includes(savedView) ? savedView : 'calendar')
const calView = ref(localStorage.getItem('dash.cal-view') || 'month')

function setMode(m) {
  mode.value = m
  localStorage.setItem('dash.view', m)
}

function setCalView(v) {
  calView.value = v
  localStorage.setItem('dash.cal-view', v)
}

const gridStart = computed(() => mondayOf(firstOfMonth(cursor.value)))
const gridEnd = computed(() => addDays(gridStart.value, 42))
const title = computed(() => {
  if (calView.value === 'year') return `${cursor.value.getFullYear()}年`
  if (calView.value === 'day') return `${selected.value.getMonth() + 1}月${selected.value.getDate()}日 周${'日一二三四五六'[selected.value.getDay()]}`
  return `${cursor.value.getFullYear()}年${cursor.value.getMonth() + 1}月`
})
const weekdays = ['一', '二', '三', '四', '五', '六', '日']

async function loadStatus() {
  try {
    const st = await api('caldav/status')
    const prevSync = status.value.lastSyncAt
    const prevSyncing = status.value.syncing
    status.value = st
    if ((prevSync !== undefined && st.lastSyncAt !== prevSync) || (prevSyncing && !st.syncing)) {
      await loadEvents(true)
      await loadTodos()
    }
  } catch (e) {
    // unauthorized is handled globally
  }
}

let lastEventRange = ''

async function loadEvents(force = false) {
  const range = `${gridStart.value.getTime()}-${gridEnd.value.getTime()}`
  if (!force && range === lastEventRange) return
  try {
    const data = await api(`events?from=${gridStart.value.getTime()}&to=${gridEnd.value.getTime()}`)
    lastEventRange = range
    events.value = Array.isArray(data) ? data : []
  } catch (e) {
    if (e.status !== 401) toast(e.message || '加载失败')
  }
}

async function loadTodos() {
  try {
    const data = await api('todos')
    todos.value = Array.isArray(data) ? data : []
  } catch (e) {
    if (e.status !== 401) toast(e.message || '加载失败')
  }
}

async function loadYear() {
  try {
    const y = cursor.value.getFullYear()
    const from = new Date(y, 0, 1).getTime()
    const to = new Date(y, 11, 31, 23, 59, 59).getTime()
    const data = await api(`events?from=${from}&to=${to}`)
    yearEvents.value = Array.isArray(data) ? data : []
  } catch (e) {
    if (e.status !== 401) toast(e.message || '加载失败')
  }
}

async function loadForView(force = false) {
  if (calView.value === 'year') await loadYear()
  else await loadEvents(force)
}

watch([cursor, calView], () => {
  loadForView()
})

const visibleTodoCalendars = computed(() => (status.value.todoCalendars || []).filter((c) => c.visible))

const yearEventsForYear = computed(() => [...yearEvents.value, ...todoEvents.value])

const todoEvents = computed(() => {
  const out = []
  for (const t of todos.value) {
    if (!t.dueDate) continue
    const s = parseKey(t.dueDate)
    const next = addDays(s, 1)
    out.push({
      isTodo: true,
      todoId: t.id,
      done: !!t.done,
      todoTime: t.dueTime || '',
      eventId: `todo:${t.id}`,
      calendarId: t.calendarId,
      calendarName: t.calendarName,
      color: t.color || '#3B6EF5',
      summary: t.title || '',
      description: t.notes || '',
      allDay: true,
      allDayStart: t.dueDate,
      allDayEnd: dayKey(next),
      start: s.getTime(),
      end: next.getTime(),
      recurring: false
    })
  }
  return out
})

const calendarEvents = computed(() => [...events.value, ...todoEvents.value])

const dayMap = computed(() => {
  const map = {}
  for (const ev of calendarEvents.value) {
    if (ev.allDay) {
      let d = parseKey(ev.allDayStart)
      const end = parseKey(ev.allDayEnd)
      let guard = 0
      while (d < end && guard < 400) {
        if (!map[dayKey(d)]) map[dayKey(d)] = []
        map[dayKey(d)].push(ev)
        d = addDays(d, 1)
        guard++
      }
    } else {
      const k = dayKey(new Date(ev.start))
      if (!map[k]) map[k] = []
      map[k].push(ev)
    }
  }
  for (const k in map) {
    map[k].sort((a, b) => (Number(b.allDay) - Number(a.allDay)) || (a.start - b.start))
  }
  return map
})

const days = computed(() => {
  const todayKey = dayKey(new Date())
  const selKey = dayKey(selected.value)
  const out = []
  for (let i = 0; i < 42; i++) {
    const date = addDays(gridStart.value, i)
    const key = dayKey(date)
    const list = dayMap.value[key] || []
    const colors = []
    for (const ev of list) {
      const c = ev.color || '#3B6EF5'
      if (!colors.includes(c) && colors.length < 3) colors.push(c)
    }
    out.push({
      key,
      date,
      day: date.getDate(),
      inMonth: date.getMonth() === cursor.value.getMonth(),
      isToday: key === todayKey,
      isSelected: key === selKey,
      colors
    })
  }
  return out
})

const selectedList = computed(() => dayMap.value[dayKey(selected.value)] || [])
const selectedTitle = computed(() => `${selected.value.getMonth() + 1}月${selected.value.getDate()}日`)
const selectedWeek = computed(() => {
  const wd = `星期${'日一二三四五六'[selected.value.getDay()]}`
  return dayKey(selected.value) === dayKey(new Date()) ? `今天 · ${wd}` : wd
})
const visibleCalendars = computed(() => (status.value.calendars || []).filter((c) => c.visible))

function timeLabel(ev) {
  if (ev.allDay) {
    const n = Math.round((parseKey(ev.allDayEnd) - parseKey(ev.allDayStart)) / 86400000)
    return n > 1 ? `全天 · ${n} 天` : '全天'
  }
  const s = new Date(ev.start)
  const e = new Date(ev.end)
  const hm = (d) => `${pad(d.getHours())}:${pad(d.getMinutes())}`
  if (dayKey(s) !== dayKey(e)) {
    return `${hm(s)} – ${e.getMonth() + 1}月${e.getDate()}日 ${hm(e)}`
  }
  return `${hm(s)} – ${hm(e)}`
}

function shift(n) {
  if (calView.value === 'year') {
    cursor.value = new Date(cursor.value.getFullYear() + n, 0, 1)
  } else if (calView.value === 'day') {
    selected.value = addDays(selected.value, n)
    cursor.value = firstOfMonth(selected.value)
  } else {
    cursor.value = new Date(cursor.value.getFullYear(), cursor.value.getMonth() + n, 1)
  }
}

function miniShift(n) {
  const y = cursor.value.getFullYear()
  const m = cursor.value.getMonth() + n
  const lastDay = new Date(y, m + 1, 0).getDate()
  const day = Math.min(selected.value.getDate(), lastDay)
  selected.value = new Date(y, m, day)
  cursor.value = new Date(y, m, 1)
}

function goToday() {
  const t = startOfDay(new Date())
  cursor.value = firstOfMonth(t)
  selected.value = t
}

function pickDay(d) {
  selected.value = startOfDay(d)
  if (d.getMonth() !== cursor.value.getMonth() || d.getFullYear() !== cursor.value.getFullYear()) {
    cursor.value = firstOfMonth(d)
  }
}

function pickDayFromYear(d) {
  selected.value = startOfDay(d)
  cursor.value = firstOfMonth(d)
  setCalView('day')
}

function sheetCalendars(ev) {
  const all = status.value.calendars || []
  const vis = all.filter((c) => c.visible)
  if (ev && ev.calendarId && !vis.some((c) => c.id === ev.calendarId)) {
    const hidden = all.find((c) => c.id === ev.calendarId)
    if (hidden) vis.push(hidden)
  }
  return vis
}

function openNew(range) {
  if (!status.value.connected || !visibleCalendars.value.length) {
    settingsOpen.value = true
    return
  }
  const hasRange = range && range.start && range.end
  eventSheet.value = {
    event: null,
    date: selected.value,
    start: hasRange ? range.start : null,
    end: hasRange ? range.end : null
  }
}

function openEdit(ev) {
  if (ev && ev.isTodo) {
    openTodo(ev.todoId)
    return
  }
  eventSheet.value = { event: ev, date: null }
}

function openTodo(todoOrId) {
  const id = todoOrId && typeof todoOrId === 'object' ? todoOrId.id : todoOrId
  const t = todos.value.find((x) => x.id === id)
  if (!t) return
  todoSheet.value = { todo: t, calendarId: t.calendarId, date: null }
}

function openNewTodo(payload) {
  if (payload && typeof payload === 'object') {
    todoSheet.value = {
      todo: null,
      calendarId: payload.calendarId ?? null,
      date: null,
      preset: payload.preset || null
    }
    return
  }
  todoSheet.value = { todo: null, calendarId: payload, date: null, preset: null }
}

function onTodoSaved() {
  todoSheet.value = null
  loadTodos()
  toast('已保存')
}

function onTodoDeleted() {
  todoSheet.value = null
  loadTodos()
  toast('已删除')
}

async function toggleTodo(t) {
  if (!t) return
  const target = !t.done
  t.done = target
  try {
    const saved = await api(`todos/${t.id}`, {
      method: 'PUT',
      body: {
        calendarId: t.calendarId,
        title: t.title,
        notes: t.notes || '',
        dueDate: t.dueDate || null,
        dueTime: t.dueTime || null,
        priority: t.priority || 0,
        done: target
      }
    })
    const i = todos.value.findIndex((x) => x.id === t.id)
    if (i >= 0) todos.value[i] = saved
  } catch (e) {
    t.done = !target
    toast(e.message || '更新失败')
    loadTodos()
  }
}

async function onMove({ ev, start, end }) {
  const oldStart = ev.start
  const oldEnd = ev.end
  ev.start = start
  ev.end = end
  try {
    await api(`events/${ev.eventId}`, {
      method: 'PUT',
      body: {
        calendarId: ev.calendarId,
        summary: ev.summary || '',
        location: ev.location || '',
        description: ev.description || '',
        allDay: false,
        start,
        end
      }
    })
    toast('已移动')
    loadForView(true)
  } catch (e) {
    ev.start = oldStart
    ev.end = oldEnd
    toast(e.message || '移动失败')
  }
}

function onSaved() {
  eventSheet.value = null
  loadForView(true)
  toast('已保存')
}

function onDeleted() {
  eventSheet.value = null
  loadForView(true)
  toast('已删除')
}

function onStatus(st) {
  status.value = st
  loadForView(true)
  loadTodos()
}

async function syncNow() {
  if (status.value.syncing) return
  try {
    status.value = await api('sync', { method: 'POST' })
    loadTodos()
  } catch (e) {
    toast(e.message || '同步失败')
  }
}

function onVisible() {
  if (!document.hidden) loadStatus()
}

let statusTimer = null

onMounted(async () => {
  await loadStatus()
  await loadForView()
  await loadTodos()
  statusTimer = setInterval(() => {
    if (!document.hidden) loadStatus()
  }, 4000)
  document.addEventListener('visibilitychange', onVisible)
})

onBeforeUnmount(() => {
  clearInterval(statusTimer)
  document.removeEventListener('visibilitychange', onVisible)
})
</script>

<template>
  <div class="shell" :class="{ 'day-mode': mode === 'calendar' && calView === 'day' }">
    <header class="top">
      <div class="top-mode">
        <div class="view-switch">
          <button :class="{ on: mode === 'calendar' }" @click="setMode('calendar')">日历</button>
          <button :class="{ on: mode === 'todo' }" @click="setMode('todo')">待办</button>
        </div>
      </div>
      <div class="top-bar">
        <div class="top-left">
          <template v-if="mode === 'calendar'">
            <div class="month-nav">
              <button class="nav-btn" @click="shift(-1)" aria-label="上一个">
                <Icon name="chevron-left" :size="18" />
              </button>
              <h1 class="month-title" @click="goToday">{{ title }}</h1>
              <button class="nav-btn" @click="shift(1)" aria-label="下一个">
                <Icon name="chevron-right" :size="18" />
              </button>
            </div>
          </template>
          <h1 v-else class="month-title page-title">待办</h1>
        </div>
        <div class="top-center">
          <div v-if="mode === 'calendar'" class="view-switch sub">
            <button :class="{ on: calView === 'day' }" @click="setCalView('day')">日</button>
            <button :class="{ on: calView === 'month' }" @click="setCalView('month')">月</button>
            <button :class="{ on: calView === 'year' }" @click="setCalView('year')">年</button>
          </div>
        </div>
        <div class="top-actions">
          <button class="icon-btn" :class="{ spin: status.syncing }" @click="syncNow" aria-label="同步">
            <Icon name="refresh" :size="19" />
          </button>
          <button class="icon-btn" @click="settingsOpen = true" aria-label="设置">
            <Icon name="sliders" :size="19" />
            <span v-if="!status.connected || !status.todoConnected" class="dot-badge"></span>
          </button>
        </div>
      </div>
    </header>

    <template v-if="mode === 'calendar'">
      <main v-if="calView === 'month'" class="grid">
        <section class="card month-card">
          <div class="weekdays">
            <span v-for="w in weekdays" :key="w">{{ w }}</span>
          </div>
          <div class="days">
            <button
              v-for="d in days"
              :key="d.key"
              class="day"
              :class="{ out: !d.inMonth, sel: d.isSelected, today: d.isToday }"
              @click="pickDay(d.date)"
            >
              <span class="num">{{ d.day }}</span>
              <span class="dots">
                <i v-for="c in d.colors" :key="c" :style="{ background: c }"></i>
              </span>
            </button>
          </div>
        </section>

        <section class="card agenda-card">
          <div class="agenda-head">
            <div>
              <div class="agenda-date">{{ selectedTitle }}</div>
              <div class="agenda-week">{{ selectedWeek }}</div>
            </div>
            <button class="add-btn" @click="openNew()" aria-label="新建日程">
              <Icon name="plus" :size="20" />
            </button>
          </div>

          <div v-if="selectedList.length" class="agenda-list">
            <template v-for="ev in selectedList" :key="ev.eventId + ':' + ev.start">
              <div v-if="ev.isTodo" class="ev ev-todo" :class="{ done: ev.done }" role="button" tabindex="0" @click="openEdit(ev)" @keydown.enter="openEdit(ev)">
                <button
                  class="todo-check"
                  :class="{ on: ev.done }"
                  :style="{ '--c': ev.color }"
                  @click.stop="toggleTodo(todos.find((t) => t.id === ev.todoId))"
                >
                  <Icon v-if="ev.done" name="check" :size="13" />
                </button>
                <div class="ev-main">
                  <div class="ev-title">{{ ev.summary || '未命名' }}</div>
                  <div class="ev-meta">
                    <span>{{ ev.todoTime || '全天' }}</span>
                    <span class="ev-loc"><Icon name="todo" :size="12" />{{ ev.calendarName }}</span>
                  </div>
                  <div v-if="prefs.eventDetail && ev.description" class="ev-desc">{{ ev.description }}</div>
                </div>
              </div>
              <button v-else class="ev" @click="openEdit(ev)">
                <span class="ev-color" :style="{ background: ev.color }"></span>
                <div class="ev-main">
                  <div class="ev-title">{{ ev.summary || '未命名' }}</div>
                  <div class="ev-meta">
                    <span>{{ timeLabel(ev) }}</span>
                    <span v-if="prefs.eventDetail && ev.location" class="ev-loc"><Icon name="pin" :size="12" />{{ ev.location }}</span>
                  </div>
                  <div v-if="prefs.eventDetail && ev.description" class="ev-desc">{{ ev.description }}</div>
                </div>
              </button>
            </template>
          </div>
          <div v-else class="empty">
            <Icon name="calendar" :size="26" />
            <span>今日有空</span>
          </div>
        </section>
      </main>

      <main v-else-if="calView === 'day'" class="day-grid">
        <section class="card mini-month">
          <header class="mini-head">
            <button class="mini-nav" @click="miniShift(-1)" aria-label="上个月">
              <Icon name="chevron-left" :size="16" />
            </button>
            <span class="mini-title">{{ cursor.getFullYear() }}年{{ cursor.getMonth() + 1 }}月</span>
            <button class="mini-nav" @click="miniShift(1)" aria-label="下个月">
              <Icon name="chevron-right" :size="16" />
            </button>
          </header>
          <div class="weekdays">
            <span v-for="w in weekdays" :key="w">{{ w }}</span>
          </div>
          <div class="days">
            <button
              v-for="d in days"
              :key="d.key"
              class="day"
              :class="{ out: !d.inMonth, sel: d.isSelected, today: d.isToday }"
              @click="pickDay(d.date)"
            >
              <span class="num">{{ d.day }}</span>
              <span class="dots">
                <i v-for="c in d.colors" :key="c" :style="{ background: c }"></i>
              </span>
            </button>
          </div>
        </section>
        <DayView
          :events="calendarEvents"
          :selected="selected"
          @pick="pickDay"
          @edit="openEdit"
          @new="openNew"
          @move="onMove"
        />
      </main>

      <YearView
        v-else
        :year="cursor.getFullYear()"
        :focus-month="cursor.getMonth()"
        :events="yearEventsForYear"
        :selected="selected"
        @pick="pickDayFromYear"
      />
    </template>

    <TodoView
      v-else
      :todos="todos"
      :calendars="visibleTodoCalendars"
      :connected="status.todoConnected"
      @toggle="toggleTodo"
      @edit="openTodo"
      @new="openNewTodo"
    />

    <nav class="tabbar" aria-label="视图">
      <button :class="{ on: mode === 'calendar' }" @click="setMode('calendar')">
        <Icon name="calendar" :size="19" /><span>日历</span>
      </button>
      <button :class="{ on: mode === 'todo' }" @click="setMode('todo')">
        <Icon name="todo" :size="19" /><span>待办</span>
      </button>
    </nav>
  </div>

  <EventSheet
    v-if="eventSheet"
    :event="eventSheet.event"
    :date="eventSheet.date"
    :start-time="eventSheet.start"
    :end-time="eventSheet.end"
    :calendars="sheetCalendars(eventSheet.event)"
    :default-calendar-id="pickDefaultCalendar(visibleCalendars)"
    @close="eventSheet = null"
    @saved="onSaved"
    @deleted="onDeleted"
  />

  <TodoSheet
    v-if="todoSheet"
    :todo="todoSheet.todo"
    :calendars="visibleTodoCalendars"
    :default-calendar-id="todoSheet.calendarId"
    :date="todoSheet.date"
    :preset="todoSheet.preset || null"
    @close="todoSheet = null"
    @saved="onTodoSaved"
    @deleted="onTodoDeleted"
  />

  <SettingsSheet
    v-if="settingsOpen"
    :status="status"
    @close="settingsOpen = false"
    @updated="onStatus"
    @logout="emit('logout')"
  />
</template>

<style scoped>
.shell {
  max-width: 1480px;
  margin: 0 auto;
  padding: 0 32px 90px;
}

.top {
  position: sticky;
  top: 0;
  z-index: 20;
  display: flex;
  flex-direction: column;
  gap: 10px;
  margin: 0 -6px 14px;
  padding: 16px 6px 8px;
  background: var(--bg);
}

.top-mode {
  display: flex;
  justify-content: center;
}

.top-mode .view-switch {
  width: 320px;
}

.ev-todo {
  align-items: flex-start;
  cursor: pointer;
}

.ev-todo.done .ev-title {
  color: var(--muted);
  text-decoration: line-through;
}

.todo-check {
  width: 22px;
  height: 22px;
  border-radius: 50%;
  border: 1.8px solid color-mix(in srgb, var(--c) 55%, var(--muted));
  display: flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  flex: none;
  margin-top: 1px;
}

.todo-check.on {
  background: var(--c);
  border-color: var(--c);
}

.top-bar {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto minmax(0, 1fr);
  align-items: center;
  gap: 12px;
}

.top-left {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.top-center {
  display: flex;
  justify-content: center;
  min-width: 0;
}

.month-nav {
  display: flex;
  align-items: center;
  gap: 4px;
  min-width: 0;
}

.month-title {
  font-size: 26px;
  font-weight: 700;
  letter-spacing: -0.02em;
  padding: 0 6px;
  cursor: pointer;
  white-space: nowrap;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
}

.nav-btn {
  width: 34px;
  height: 34px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--ink2);
  background: var(--card);
  box-shadow: var(--sh);
  flex: none;
  transition: transform 0.15s ease;
}

.nav-btn:active {
  transform: scale(0.92);
}

.top-actions {
  display: flex;
  gap: 10px;
  justify-self: end;
}

.dot-badge {
  position: absolute;
  top: 8px;
  right: 8px;
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--blue);
  box-shadow: 0 0 0 2px var(--card);
}

.spin {
  animation: spin 1s linear infinite;
}

.page-title {
  padding-left: 4px;
}

.tabbar {
  display: none;
}

.view-switch {
  display: flex;
  width: 236px;
  padding: 3px;
  gap: 3px;
  background: var(--card);
  border-radius: 999px;
  box-shadow: var(--sh);
}

.view-switch button {
  flex: 1;
  padding: 7px 0;
  border-radius: 999px;
  font-size: 13px;
  font-weight: 600;
  color: var(--muted);
  transition: background 0.18s ease, color 0.18s ease;
}

.view-switch button.on {
  background: var(--blue);
  color: #fff;
}

.view-switch.sub {
  width: 236px;
  flex: none;
}

.view-switch.sub button {
  padding: 7px 0;
  font-size: 13px;
}

.grid {
  display: grid;
  grid-template-columns: minmax(0, 1.05fr) minmax(0, 0.95fr);
  gap: 24px;
  align-items: start;
}

.day-grid {
  display: grid;
  grid-template-columns: 320px minmax(0, 1fr);
  gap: 24px;
  align-items: start;
}

.mini-month {
  padding: 16px 10px 12px;
  position: sticky;
  top: 118px;
}

.mini-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 4px 12px;
}

.mini-title {
  font-size: 15px;
  font-weight: 700;
  letter-spacing: -0.01em;
}

.mini-nav {
  width: 28px;
  height: 28px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--ink2);
  background: var(--fill);
}

.mini-month .day {
  height: 44px;
  padding-top: 3px;
  gap: 2px;
}

.mini-month .num {
  width: 28px;
  height: 28px;
  font-size: 13px;
}

.month-card {
  padding: 22px 18px 18px;
}

.weekdays {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  margin-bottom: 10px;
}

.weekdays span {
  text-align: center;
  font-size: 12px;
  font-weight: 600;
  color: var(--muted);
  padding: 4px 0;
}

.days {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  row-gap: 4px;
}

.day {
  height: 66px;
  display: flex;
  flex-direction: column;
  align-items: center;
  padding-top: 6px;
  gap: 5px;
  border-radius: 18px;
  transition: background 0.15s ease;
}

.day:hover {
  background: var(--fill);
}

.num {
  width: 36px;
  height: 36px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 15px;
  font-weight: 500;
  font-variant-numeric: tabular-nums;
  letter-spacing: -0.01em;
  transition: background 0.15s ease, color 0.15s ease;
}

.day.out .num {
  opacity: 0.32;
}

.day.today .num {
  background: var(--blue-soft);
  color: var(--blue-deep);
  font-weight: 700;
}

.day.sel .num {
  background: var(--blue);
  color: #fff;
  font-weight: 600;
  opacity: 1;
}

.dots {
  display: flex;
  gap: 3px;
  height: 6px;
}

.dots i {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  display: block;
}

.agenda-card {
  padding: 22px;
}

.agenda-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 16px;
}

.agenda-date {
  font-size: 22px;
  font-weight: 700;
  letter-spacing: -0.02em;
}

.agenda-week {
  font-size: 13px;
  font-weight: 500;
  color: var(--muted);
  margin-top: 2px;
}

.add-btn {
  width: 38px;
  height: 38px;
  border-radius: 50%;
  background: var(--blue);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  box-shadow: 0 4px 12px rgba(59, 110, 245, 0.32);
  flex: none;
  transition: transform 0.15s ease;
}

.add-btn:active {
  transform: scale(0.93);
}

.agenda-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.ev {
  display: flex;
  align-items: stretch;
  gap: 12px;
  width: 100%;
  text-align: left;
  padding: 12px 14px 12px 12px;
  background: var(--fill);
  border-radius: 18px;
  transition: transform 0.15s ease;
}

.ev:active {
  transform: scale(0.99);
}

.ev-color {
  width: 4px;
  border-radius: 99px;
  flex: none;
}

.ev-main {
  min-width: 0;
  flex: 1;
}

.ev-title {
  font-size: 15px;
  font-weight: 600;
  letter-spacing: -0.01em;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ev-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px 10px;
  margin-top: 3px;
  font-size: 13px;
  color: var(--muted);
  font-variant-numeric: tabular-nums;
}

.ev-loc {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  min-width: 0;
}

.ev-desc {
  margin-top: 4px;
  font-size: 12.5px;
  line-height: 1.4;
  color: var(--muted);
  white-space: pre-line;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  word-break: break-word;
}

.empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  padding: 44px 0 34px;
  color: var(--muted);
  font-size: 13px;
}

@media (min-width: 1200px) {
  .day-grid {
    grid-template-columns: 360px minmax(0, 1fr);
  }
}

@media (max-width: 860px) {
  .shell {
    padding: 0 14px calc(92px + env(safe-area-inset-bottom, 0px));
  }

  .shell.day-mode {
    padding-bottom: 12px;
  }

  .top {
    margin: 0 -14px 10px;
    padding: 8px 14px 4px;
    gap: 0;
  }

  .top-mode {
    display: none;
  }

  .tabbar {
    display: flex;
    position: fixed;
    left: 50%;
    bottom: calc(12px + env(safe-area-inset-bottom, 0px));
    transform: translateX(-50%);
    z-index: 40;
    gap: 2px;
    padding: 5px;
    border-radius: 999px;
    background: color-mix(in srgb, var(--card) 80%, transparent);
    -webkit-backdrop-filter: saturate(180%) blur(20px);
    backdrop-filter: saturate(180%) blur(20px);
    box-shadow: inset 0 0 0 0.5px var(--line), 0 8px 28px rgba(0, 0, 0, 0.14);
  }

  .tabbar button {
    display: flex;
    align-items: center;
    gap: 5px;
    height: 44px;
    padding: 0 16px;
    border-radius: 999px;
    font-size: 14px;
    font-weight: 600;
    color: var(--muted);
    transition: background 0.18s ease, color 0.18s ease;
  }

  .tabbar button.on {
    background: var(--blue);
    color: #fff;
  }

  .top-left {
    gap: 6px;
  }

  .view-switch {
    width: 200px;
  }

  .view-switch.sub {
    width: 150px;
  }

  .view-switch button {
    padding: 6px 0;
    font-size: 12.5px;
  }

  .view-switch.sub button {
    padding: 6px 0;
    font-size: 12.5px;
  }

  .month-title {
    font-size: 21px;
  }

  .month-nav {
    gap: 2px;
  }

  .nav-btn {
    width: 30px;
    height: 30px;
  }

  .icon-btn {
    width: 36px;
    height: 36px;
  }

  .top-actions {
    gap: 8px;
  }

  .grid {
    grid-template-columns: 1fr;
    gap: 14px;
  }

  .day-grid {
    display: block;
  }

  .mini-month {
    display: none;
  }

  .card {
    border-radius: 22px;
  }

  .month-card {
    padding: 14px 8px 10px;
  }

  .day {
    height: 50px;
    padding-top: 4px;
    gap: 3px;
    border-radius: 12px;
  }

  .num {
    width: 30px;
    height: 30px;
    font-size: 14px;
  }

  .agenda-card {
    padding: 18px 16px;
  }

  .agenda-date {
    font-size: 20px;
  }
}

@media (max-width: 480px) {
  .top-bar {
    gap: 4px;
  }

  .top-left {
    gap: 2px;
  }

  .month-nav {
    gap: 0;
  }

  .nav-btn {
    width: 26px;
    height: 26px;
  }

  .month-title {
    font-size: 17px;
    padding: 0 2px;
  }

  .view-switch.sub {
    width: 126px;
    padding: 2px;
    gap: 2px;
  }

  .view-switch.sub button {
    font-size: 12px;
    padding: 4px 0;
  }

  .top-actions {
    gap: 6px;
  }

  .icon-btn {
    width: 32px;
    height: 32px;
  }
}
</style>