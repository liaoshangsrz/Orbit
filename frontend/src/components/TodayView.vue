<script setup>
import { computed } from 'vue'
import Icon from './Icon.vue'
import { addDays, compareTasks, dayKey, eventOnDay, getTodaySummary } from '../planner'

const props = defineProps({ todos: Array, events: Array, today: Date, connected: Boolean, todoConnected: Boolean })
const emit = defineEmits(['toggle', 'editTodo', 'editEvent', 'newTodo', 'newEvent', 'batch', 'calendar'])
const key = computed(() => dayKey(props.today))
const summary = computed(() => getTodaySummary(props.todos || [], key.value))
const overdue = computed(() => summary.value.overdue.slice().sort(compareTasks))
const due = computed(() => summary.value.due.slice().sort(compareTasks))
const agenda = computed(() => (props.events || []).filter(e => !e.isTodo && eventOnDay(e, props.today)).sort((a, b) => Number(b.allDay) - Number(a.allDay) || a.start - b.start))
const upcoming = computed(() => Array.from({length: 7}, (_, i) => {
  const date = addDays(props.today, i + 1), k = dayKey(date)
  return { date, key: k, count: (props.todos || []).filter(t => !t.done && t.dueDate === k).length }
}))
const totalUpcoming = computed(() => upcoming.value.reduce((sum, day) => sum + day.count, 0))
const fmt = new Intl.DateTimeFormat('zh-CN', {month: 'long', day: 'numeric', weekday: 'long'})
const hm = new Intl.DateTimeFormat('zh-CN', {hour: '2-digit', minute: '2-digit', hour12: false})
function time(ev) {
  return ev.allDay ? '全天' : `${hm.format(new Date(ev.start))} – ${hm.format(new Date(ev.end))}`
}
</script>

<template>
  <main class="today-page">
    <div class="welcome">
      <div><p class="date-line">{{ fmt.format(today) }}</p><h2>今天，专注重要的事。</h2><p class="subline">查看待办、时间安排和接下来一周的任务。</p></div>
      <div class="welcome-actions">
        <button class="action secondary" @click="emit('batch')"><Icon name="tray" :size="18" /> 批量添加</button>
        <button class="action primary" @click="emit('newTodo')"><Icon name="plus" :size="19" /> 新建任务</button>
      </div>
    </div>

    <div class="metrics">
      <section class="metric card"><span class="metric-label"><Icon name="todo" :size="19" /> 今日待办</span><strong>{{ summary.pending.length }}</strong><span class="muted">共 {{ summary.due.length }} 项到期任务</span></section>
      <section class="metric card"><span class="metric-label"><Icon name="check" :size="19" /> 今日完成</span><strong>{{ summary.completed }}<small> / {{ summary.due.length }}</small></strong><div class="progress" role="progressbar" :aria-valuenow="summary.progress" aria-valuemin="0" aria-valuemax="100" aria-label="今日完成比例"><i :style="{ width: summary.progress + '%' }"></i></div></section>
      <section class="metric card"><span class="metric-label"><Icon name="alarm" :size="19" /> 逾期任务</span><strong :class="{ warning: overdue.length }">{{ overdue.length }}</strong><span class="muted">尚未完成的历史任务</span></section>
      <section class="metric card"><span class="metric-label"><Icon name="calendar" :size="19" /> 今日日程</span><strong>{{ agenda.length }}</strong><span class="muted">全天与定时活动</span></section>
    </div>

    <div class="today-columns">
      <section class="panel card task-panel">
        <div class="panel-head"><h3>任务清单</h3><button class="small-action" @click="emit('newTodo')"><Icon name="plus" :size="18"/> 添加</button></div>
        <div v-if="!todoConnected" class="notice">提醒列表尚未连接。可前往设置完成同步。</div>
        <template v-for="group in [{name:'逾期',items:overdue,late:true},{name:'今日',items:due,late:false}]" :key="group.name">
          <div v-if="group.items.length" class="task-group">
            <div class="group-head" :class="{ warning: group.late }">{{ group.name }} <span>{{ group.items.length }}</span></div>
            <div v-for="t in group.items" :key="t.id" class="task" :class="{ complete: t.done }">
              <button class="task-check" :class="{ checked: t.done }" :style="{ '--task-color': t.color || 'var(--blue)' }" :aria-label="t.done ? '恢复未完成：'+t.title : '完成：'+t.title" @click="emit('toggle', t)"><Icon v-if="t.done" name="check" :size="14" /></button>
              <button class="task-body" @click="emit('editTodo', t)"><span class="task-title">{{ t.title }}</span><span class="task-meta"><i :style="{background:t.color || 'var(--blue)'}"></i>{{ t.calendarName || '提醒事项' }}<span v-if="group.late"> · {{ t.dueDate }}</span><span v-if="t.dueTime"> · {{ t.dueTime }}</span></span></button>
              <span v-if="Number(t.priority) > 0 && Number(t.priority) <= 4" class="high">高优先级</span>
            </div>
          </div>
        </template>
        <div v-if="!due.length && !overdue.length" class="empty-panel"><Icon name="check" :size="27"/><strong>没有待处理的到期任务</strong><span>添加一项任务，或者安排接下来的时间。</span></div>
      </section>

      <div class="side-stack">
        <section class="panel card">
          <div class="panel-head"><h3>时间安排</h3><button class="small-action" @click="emit('newEvent')"><Icon name="plus" :size="18"/> 日程</button></div>
          <div v-if="!connected" class="notice">日历尚未连接。可前往设置连接日历。</div>
          <div v-if="agenda.length" class="agenda-stack">
            <button v-for="ev in agenda" :key="ev.eventId + ':' + ev.start" class="agenda-row" :style="{'--event-color':ev.color || 'var(--blue)'}" @click="emit('editEvent',ev)"><span class="event-time">{{ time(ev) }}</span><strong>{{ ev.summary || '未命名日程' }}</strong><span class="muted">{{ ev.calendarName || '日历' }}<span v-if="ev.location"> · {{ ev.location }}</span></span></button>
          </div>
          <div v-else class="empty-panel compact"><Icon name="calendar" :size="25"/><span>今天没有日程</span></div>
        </section>
        <section class="panel card">
          <div class="panel-head"><h3>未来 7 天</h3><button class="small-action" @click="emit('calendar')">查看周计划</button></div>
          <p class="muted next-count">{{ totalUpcoming }} 项即将到期的待办</p>
          <div class="week-summary">
            <button v-for="d in upcoming" :key="d.key" class="week-day" @click="emit('calendar', d.date)"><span>{{ '日一二三四五六'[d.date.getDay()] }}</span><div class="week-num">{{ d.date.getDate() }}</div><strong :class="{ 'has-task': d.count }">{{ d.count }}</strong></button>
          </div>
        </section>
      </div>
    </div>
  </main>
</template>

<style scoped>
.today-page{display:flex;flex-direction:column;gap:20px;padding-bottom:24px}.welcome{display:flex;align-items:flex-end;justify-content:space-between;gap:16px;padding:10px 2px 4px}.date-line{font-size:14px;font-weight:600;color:var(--blue);margin-bottom:7px}.welcome h2{font-size:clamp(25px,3vw,36px);font-weight:720;line-height:1.18;letter-spacing:-.035em}.subline{color:var(--muted);font-size:15px;margin-top:9px}.welcome-actions{display:flex;gap:9px;flex-wrap:wrap}.action{height:42px;display:flex;align-items:center;justify-content:center;gap:7px;padding:0 15px;font-weight:650;font-size:14px;border-radius:12px;white-space:nowrap}.primary{background:var(--blue);color:#fff}.secondary{background:var(--card);border:1px solid var(--sep);color:var(--ink2)}.metrics{display:grid;grid-template-columns:repeat(4,minmax(0,1fr));gap:14px}.metric{padding:20px;display:flex;flex-direction:column;gap:9px;border-radius:18px;border:1px solid var(--line);box-shadow:none}.metric-label{display:flex;align-items:center;gap:7px;font-size:14px;font-weight:650;color:var(--ink2)}.metric-label svg{color:var(--blue)}.metric strong{font-size:34px;line-height:1;font-weight:720;letter-spacing:-.04em;font-variant-numeric:tabular-nums}.metric small{font-size:17px;color:var(--muted);font-weight:550}.muted{font-size:13px;color:var(--muted)}.warning{color:var(--red)}.progress{height:7px;background:var(--fill);border-radius:99px;overflow:hidden;margin-top:5px}.progress i{height:100%;display:block;background:var(--green);border-radius:99px;transition:width .2s}.today-columns{display:grid;grid-template-columns:minmax(0,1.35fr) minmax(0,1fr);gap:16px;align-items:start}.panel{min-width:0;padding:20px;border-radius:18px;border:1px solid var(--line);box-shadow:none}.panel-head{display:flex;align-items:center;justify-content:space-between;gap:10px;padding-bottom:14px}.panel-head h3{font-size:17px;font-weight:700}.small-action{color:var(--blue);font-weight:650;font-size:13px;display:flex;align-items:center;gap:4px;padding:6px 9px;border-radius:8px}.small-action:hover{background:var(--blue-soft)}.task-group+.task-group{margin-top:16px}.group-head{font-size:13px;color:var(--muted);font-weight:650;display:flex;align-items:center;gap:8px;padding:5px 0}.group-head.warning{color:var(--red)}.group-head span{font-size:12px;min-width:22px;text-align:center;background:var(--fill);padding:2px 5px;border-radius:6px}.task{display:flex;align-items:center;gap:12px;padding:13px 2px;border-bottom:1px solid var(--sep)}.task:last-child{border-bottom:0}.task-check{width:23px;height:23px;border:1.8px solid var(--task-color);border-radius:50%;flex:none;display:grid;place-items:center}.task-check.checked{background:var(--task-color);color:#fff}.task-body{flex:1;min-width:0;text-align:left;display:flex;flex-direction:column;gap:5px}.task-title{font-weight:620;overflow-wrap:anywhere}.complete .task-title{text-decoration:line-through;color:var(--muted)}.task-meta{display:flex;align-items:center;flex-wrap:wrap;gap:4px;color:var(--muted);font-size:13px}.task-meta i{width:7px;height:7px;border-radius:50%;display:inline-block;margin-right:2px}.high{font-size:12px;color:var(--red);white-space:nowrap;background:var(--red-soft);border-radius:6px;padding:4px 6px}.notice{color:var(--muted);background:var(--fill);border-radius:9px;padding:10px;font-size:13px;margin-bottom:10px}.empty-panel{color:var(--muted);min-height:165px;display:flex;align-items:center;justify-content:center;flex-direction:column;gap:8px;text-align:center;font-size:14px}.empty-panel strong{color:var(--ink2);font-size:15px}.empty-panel.compact{min-height:90px}.side-stack{display:flex;flex-direction:column;gap:16px}.agenda-stack{display:flex;flex-direction:column;gap:10px}.agenda-row{border-left:3px solid var(--event-color);background:var(--fill);border-radius:9px;display:flex;flex-direction:column;text-align:left;gap:5px;padding:12px 13px;overflow-wrap:anywhere}.event-time{color:var(--event-color);font-weight:650;font-size:13px}.agenda-row strong{font-size:15px}.next-count{margin-top:-7px;margin-bottom:13px}.week-summary{display:grid;grid-template-columns:repeat(7,minmax(0,1fr));gap:3px}.week-day{display:flex;flex-direction:column;align-items:center;gap:5px;padding:8px 0;border-radius:9px;color:var(--muted);font-size:12px}.week-day:hover{background:var(--fill)}.week-num{font-size:16px;color:var(--ink);font-weight:650}.week-day strong{font-size:12px;color:var(--muted);min-width:22px;padding:2px 5px;border-radius:7px;background:var(--fill)}.week-day .has-task{color:var(--blue);background:var(--blue-soft)}
@media(max-width:1040px){.metrics{grid-template-columns:repeat(2,minmax(0,1fr))}.today-columns{grid-template-columns:1fr}.side-stack{display:grid;grid-template-columns:repeat(2,minmax(0,1fr))}}
@media(max-width:650px){.welcome{align-items:stretch;flex-direction:column}.welcome-actions{display:grid;grid-template-columns:1fr 1fr}.metric{padding:14px;gap:8px}.metric strong{font-size:28px}.metrics{gap:10px}.metric-label{font-size:12px}.today-page{gap:14px}.panel{padding:15px}.side-stack{display:flex}.welcome h2{font-size:27px}.subline{font-size:14px}.high{display:none}}
</style>
