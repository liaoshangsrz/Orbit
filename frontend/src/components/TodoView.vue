<script setup>
import { computed, ref, watch } from 'vue'
import Icon from './Icon.vue'
import { isHighPriority, isOverdue } from '../planner'

const props = defineProps({
  todos: { type: Array, default: () => [] },
  calendars: { type: Array, default: () => [] },
  connected: { type: Boolean, default: false }
})
const emit = defineEmits(['toggle', 'edit', 'new', 'batch'])

const pad = (n) => String(n).padStart(2, '0')
const todayKey = () => {
  const d = new Date()
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}

const filters = [
  {
    key: 'today',
    title: '今天',
    icon: 'calendar',
    colors: ['#66BBFF', '#2F8FFF'],
    emptyText: '今天没有待办',
    match: (t, tk) => !t.done && t.dueDate === tk
  },
  {
    key: 'scheduled',
    title: '计划',
    icon: 'calendar-clock',
    colors: ['#FF9A9A', '#FF5E62'],
    emptyText: '没有已计划的待办',
    match: (t) => !t.done && !!t.dueDate
  },
  {
    key: 'all',
    title: '全部',
    icon: 'tray',
    colors: ['#7A7A80', '#48484A'],
    emptyText: '暂无待办',
    match: (t) => !t.done
  },
  {
    key: 'urgent',
    title: '紧急',
    icon: 'alarm',
    colors: ['#FF8FB1', '#F45B8E'],
    emptyText: '没有紧急待办',
    match: (t) => !t.done && isHighPriority(t)
  },
  {
    key: 'overdue',
    title: '逾期',
    icon: 'alarm',
    colors: ['#F69089', '#D64545'],
    emptyText: '没有逾期任务',
    match: (t, tk) => isOverdue(t, tk)
  },
  {
    key: 'completed',
    title: '完成',
    icon: 'check',
    colors: ['#BFC5CC', '#8E8E93'],
    emptyText: '还没有完成的待办',
    match: (t) => !!t.done
  },
  {
    key: 'unscheduled',
    title: '未计划',
    icon: 'calendar-minus',
    colors: ['#7BE495', '#34C759'],
    emptyText: '没有未计划的待办',
    match: (t) => !t.done && !t.dueDate
  }
]

const activeKey = ref(null)
const activeCalId = ref(null)
const query = ref('')
const filteredTodos = computed(()=>{
  const q=query.value.trim().toLocaleLowerCase()
  return !q ? props.todos : props.todos.filter(t=>[t.title,t.notes,t.calendarName,t.location].some(v=>String(v||'').toLocaleLowerCase().includes(q)))
})
const activeFilter = computed(() => filters.find((f) => f.key === activeKey.value) || null)
const activeCal = computed(() => {
  if (activeCalId.value == null) return null
  return props.calendars.find((c) => c.id === activeCalId.value) || null
})
watch(query, value=>{ if (value.trim() && !activeFilter.value && !activeCal.value) openFilter('all') })

function openFilter(key) {
  activeCalId.value = null
  activeKey.value = key
}

function openCal(id) {
  activeKey.value = null
  activeCalId.value = id
}

function closeDetail() {
  activeKey.value = null
  activeCalId.value = null
  query.value = ''
}

function countInCal(id) {
  return props.todos.filter((t) => t.calendarId === id && !t.done).length
}

function countOf(f) {
  const tk = todayKey()
  return props.todos.filter((t) => f.match(t, tk)).length
}

function prioRank(t) {
  const p = Number(t.priority || 0)
  return p > 0 ? p : 99
}

function compareCore(a, b) {
  const pa = prioRank(a)
  const pb = prioRank(b)
  if (pa !== pb) return pa - pb
  const da = String(a.dueDate || '9999-99-99')
  const db = String(b.dueDate || '9999-99-99')
  if (da !== db) return da.localeCompare(db)
  const ta = String(a.dueTime || '99:99')
  const tb = String(b.dueTime || '99:99')
  if (ta !== tb) return ta.localeCompare(tb)
  return (a.id || 0) - (b.id || 0)
}

function sortItems(list) {
  return list.slice().sort(compareCore)
}

function sortCalendarItems(list) {
  return list.slice().sort((a, b) => {
    if (!!a.done !== !!b.done) return a.done ? 1 : -1
    return compareCore(a, b)
  })
}

const groups = computed(() => {
  if (activeCal.value) {
    const c = activeCal.value
    return [{ cal: c, items: sortCalendarItems(filteredTodos.value.filter((t) => t.calendarId === c.id)) }]
  }
  const f = activeFilter.value
  if (!f) return []
  const tk = todayKey()
  const all = props.calendars.map((c) => {
    const list = sortItems(filteredTodos.value.filter((t) => t.calendarId === c.id && f.match(t, tk)))
    return { cal: c, items: list }
  })
  if (f.key === 'all' || f.key === 'today' || f.key === 'scheduled' || f.key === 'unscheduled') return all
  return all.filter((g) => g.items.length)
})

function presetForNew() {
  const k = activeKey.value
  if (k === 'today' || k === 'scheduled') return { dueDate: todayKey() }
  if (k === 'urgent') return { priority: 1 }
  return null
}

function newIn(calId) {
  emit('new', { calendarId: calId, preset: presetForNew() })
}

function dueLabel(t) {
  if (!t.dueDate) return ''
  const tk = todayKey()
  const d = new Date()
  const tomorrow = new Date(d.getFullYear(), d.getMonth(), d.getDate() + 1)
  const tkTomorrow = `${tomorrow.getFullYear()}-${pad(tomorrow.getMonth() + 1)}-${pad(tomorrow.getDate())}`
  let base
  if (t.dueDate === tk) base = '今天'
  else if (t.dueDate === tkTomorrow) base = '明天'
  else {
    const [y, m, dd] = t.dueDate.split('-').map(Number)
    base = y !== d.getFullYear() ? `${y}年${m}月${dd}日` : `${m}月${dd}日`
  }
  return t.dueTime ? `${base} ${t.dueTime}` : base
}

function overdue(t) {
  return isOverdue(t, todayKey())
}

function priorityLevel(t) {
  const p = Number(t.priority || 0)
  if (p >= 1 && p <= 4) return '高'
  if (p === 5) return '中'
  if (p >= 6 && p <= 9) return '低'
  return ''
}

function priorityMark(t) {
  return { 高: '!!!', 中: '!!', 低: '!' }[priorityLevel(t)] || ''
}
</script>

<template>
  <div class="todo-toolbar"><label class="todo-search"><Icon name="search" :size="18"/><input v-model="query" placeholder="搜索标题、备注、地点" aria-label="搜索任务"/></label><button v-if="connected" class="batch-action" @click="emit('batch')"><Icon name="plus" :size="17"/> 快速添加</button></div>
  <div v-if="!activeFilter && !activeCal" class="todo-home">
    <div class="cards-grid">
      <button
        v-for="f in filters"
        :key="f.key"
        class="t-card"
        :style="{ background: `linear-gradient(135deg, ${f.colors[0]}, ${f.colors[1]})` }"
        @click="openFilter(f.key)"
      >
        <span class="t-card-top">
          <Icon :name="f.icon" :size="24" />
          <span class="t-card-count">{{ countOf(f) }}</span>
        </span>
        <span class="t-card-title">{{ f.title }}</span>
      </button>
    </div>

    <div v-if="calendars.length" class="lists-card">
      <button v-for="c in calendars" :key="c.id" class="list-row" @click="openCal(c.id)">
        <span class="list-ico" :style="{ background: c.color || '#3B6EF5' }">
          <Icon name="todo" :size="15" />
        </span>
        <span class="list-name">{{ c.name }}</span>
        <span class="list-count">{{ countInCal(c.id) }}</span>
        <span class="list-chev"><Icon name="chevron-right" :size="15" /></span>
      </button>
    </div>
  </div>

  <div v-else class="detail">
    <div class="detail-head">
      <button class="back-btn" aria-label="返回待办" @click="closeDetail">
        <Icon name="chevron-left" :size="18" />
      </button>
      <span class="detail-title">{{ activeCal ? activeCal.name : activeFilter.title }}</span>
    </div>

    <div v-if="groups.length" class="todo-wrap">
      <section v-for="g in groups" :key="g.cal.id" class="card todo-col">
        <header class="t-head">
          <span class="t-name">
            <i :style="{ background: g.cal.color }"></i>
            {{ g.cal.name }}
            <span class="t-count">{{ g.items.length }}</span>
          </span>
          <button v-if="connected" class="t-add" @click="newIn(g.cal.id)" :aria-label="'新建提醒'">
            <Icon name="plus" :size="16" />
          </button>
        </header>

        <div v-if="g.items.length" class="t-list">
          <div
            v-for="t in g.items"
            :key="t.id"
            class="t-item"
            :class="{ done: t.done }"
            role="button"
            tabindex="0"
            @click="emit('edit', t)"
            @keydown.enter="emit('edit', t)"
          >
            <button
              class="t-check"
              :class="{ on: t.done }"
              :style="{ '--c': g.cal.color }"
              :aria-label="t.done ? '标记为未完成' : '标记为已完成'"
              @click.stop="emit('toggle', t)"
            >
              <Icon v-if="t.done" name="check" :size="13" />
            </button>
            <div class="t-main">
              <div class="t-title">{{ t.title }}</div>
              <div v-if="t.dueDate || priorityMark(t)" class="t-meta">
                <div v-if="t.dueDate" class="t-due" :class="overdue(t) ? 'over' : ''">
                  <Icon name="calendar" :size="12" />{{ dueLabel(t) }}
                </div>
                <span v-if="priorityMark(t)" class="t-prio" :class="'p' + priorityLevel(t)">{{ priorityMark(t) }}</span>
              </div>
              <div v-if="t.notes" class="t-notes">{{ t.notes }}</div>
            </div>
          </div>
        </div>
        <div v-else class="t-empty">暂无提醒</div>
      </section>
    </div>

    <div v-else-if="!calendars.length" class="todo-empty">
      <Icon name="todo" :size="28" />
      <span>暂无可同步的提醒列表</span>
    </div>
    <div v-else class="todo-empty">
      <Icon :name="activeCal ? 'todo' : activeFilter.icon" :size="28" />
      <span>{{ activeCal ? '暂无提醒' : activeFilter.emptyText }}</span>
    </div>
  </div>
</template>

<style scoped>
.todo-toolbar{display:flex;align-items:center;gap:12px;margin-bottom:16px}.todo-search{display:flex;align-items:center;gap:8px;padding:9px 12px;background:var(--card);border:1px solid var(--sep);border-radius:10px;flex:1;min-width:0;color:var(--muted)}.todo-search input{background:none;border:none;min-width:0;width:100%;font-size:14px}.todo-search:focus-within{border-color:var(--blue)}.batch-action{background:var(--blue);color:#fff;padding:10px 14px;border-radius:10px;font-size:14px;font-weight:650;display:flex;align-items:center;gap:5px;flex:none;white-space:nowrap}.todo-home .cards-grid{grid-template-columns:repeat(auto-fit,minmax(140px,1fr))}.todo-home .t-card{min-height:118px;border-radius:16px}.todo-home .lists-card{border-radius:16px}@media(max-width:520px){.todo-home .cards-grid{grid-template-columns:repeat(2,minmax(0,1fr))}.todo-home .t-card{min-height:105px}}
.todo-home {
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.cards-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
  gap: 12px;
}

.lists-card {
  background: var(--card);
  border-radius: 22px;
  box-shadow: var(--sh);
  overflow: hidden;
}

.list-row {
  position: relative;
  display: flex;
  align-items: center;
  gap: 12px;
  width: 100%;
  height: 64px;
  padding: 0 16px;
  text-align: left;
  cursor: pointer;
  transition: background 0.15s ease;
}

.list-row:active {
  background: var(--fill);
}

.list-row + .list-row::before {
  content: '';
  position: absolute;
  top: 0;
  left: 62px;
  right: 0;
  height: 1px;
  background: var(--sep);
}

.list-ico {
  width: 34px;
  height: 34px;
  border-radius: 50%;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  flex: none;
}

.list-name {
  flex: 1;
  min-width: 0;
  font-size: 16px;
  font-weight: 600;
  color: var(--ink);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.list-count {
  font-size: 16px;
  color: var(--muted);
  font-variant-numeric: tabular-nums;
}

.list-chev {
  display: inline-flex;
  color: var(--muted);
  opacity: 0.7;
}

.t-card {
  display: flex;
  flex-direction: column;
  align-items: stretch;
  justify-content: space-between;
  height: 128px;
  padding: 14px;
  border-radius: 22px;
  color: #fff;
  text-align: left;
  box-shadow: 0 6px 18px rgba(0, 0, 0, 0.1);
  transition: transform 0.15s ease;
}

.t-card:active {
  transform: scale(0.97);
}

.t-card-top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
}

.t-card-count {
  font-size: 27px;
  font-weight: 700;
  line-height: 1;
  font-variant-numeric: tabular-nums;
}

.t-card-title {
  font-size: 16px;
  font-weight: 600;
}

.detail-head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 14px;
}

.back-btn {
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

.back-btn:active {
  transform: scale(0.92);
}

.detail-title {
  font-size: 20px;
  font-weight: 700;
  letter-spacing: -0.01em;
}

.todo-wrap {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(320px, 100%), 1fr));
  gap: 16px;
  align-items: start;
}

.todo-col {
  padding: 16px 14px 14px;
  min-width: 0;
}

.t-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 2px 4px 10px;
}

.t-name {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 15px;
  font-weight: 650;
  letter-spacing: -0.01em;
  min-width: 0;
}

.t-name i {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  display: block;
  flex: none;
}

.t-count {
  font-size: 12px;
  font-weight: 600;
  color: var(--muted);
  font-variant-numeric: tabular-nums;
}

.t-add {
  width: 28px;
  height: 28px;
  border-radius: 50%;
  background: var(--fill);
  color: var(--ink2);
  display: flex;
  align-items: center;
  justify-content: center;
  flex: none;
}

.t-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.t-item {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 11px 12px;
  border-radius: 16px;
  background: var(--fill);
  cursor: pointer;
  transition: transform 0.15s ease;
}

.t-item:active {
  transform: scale(0.99);
}

.t-check {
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

.t-check.on {
  background: var(--c);
  border-color: var(--c);
}

.t-main {
  min-width: 0;
  flex: 1;
}

.t-title {
  font-size: 14.5px;
  font-weight: 600;
  line-height: 1.35;
  overflow-wrap: anywhere;
}

.t-item.done .t-title {
  color: var(--muted);
  text-decoration: line-through;
}

.t-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 4px;
}

.t-due {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: var(--muted);
  font-variant-numeric: tabular-nums;
}

.t-prio {
  font-size: 11px;
  font-weight: 700;
  padding: 1px 6px;
  border-radius: 999px;
}

.t-prio.p高 {
  color: #d92c20;
  background: rgba(255, 59, 48, 0.12);
}

.t-prio.p中 {
  color: #b86a00;
  background: rgba(255, 149, 0, 0.14);
}

.t-prio.p低 {
  color: var(--muted);
  background: var(--card);
}

.t-due.over {
  color: var(--red);
}

.t-notes {
  margin-top: 4px;
  font-size: 12.5px;
  color: var(--muted);
  line-height: 1.4;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  overflow-wrap: anywhere;
}

.t-empty {
  padding: 22px 0 18px;
  text-align: center;
  font-size: 13px;
  color: var(--muted);
}

.todo-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  padding: 70px 0;
  color: var(--muted);
  font-size: 13px;
}

@media (max-width: 860px) {
  .cards-grid {
    grid-template-columns: 1fr 1fr;
    gap: 10px;
  }

  .t-card {
    height: 118px;
    border-radius: 20px;
    padding: 12px;
  }

  .todo-wrap {
    grid-template-columns: 1fr;
    gap: 12px;
  }
}
</style>
