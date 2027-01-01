<script setup>
import { computed } from 'vue'
import Icon from './Icon.vue'
import { addDays, dayKey, eventOnDay, mondayOf } from '../planner'

const props = defineProps({ selected: Date, today: Date, events: Array })
const emit = defineEmits(['pick', 'edit', 'new', 'newTodo', 'toggle'])
const week = computed(() => Array.from({length:7}, (_,i) => {
  const date = addDays(mondayOf(props.selected), i), key = dayKey(date)
  const list = (props.events || []).filter(ev => eventOnDay(ev, date))
  return {date,key, todos: list.filter(ev=>ev.isTodo).sort((a,b)=>Number(a.done)-Number(b.done)||String(a.todoTime||'99:99').localeCompare(b.todoTime||'99:99')), allDay:list.filter(ev=>ev.allDay&&!ev.isTodo), timed:list.filter(ev=>!ev.allDay).sort((a,b)=>a.start-b.start)}
}))
const format = new Intl.DateTimeFormat('zh-CN',{hour:'2-digit',minute:'2-digit',hour12:false})
function eventTime(ev, date) {
  const start = Math.max(ev.start, addDays(date,0).getTime())
  const end = Math.min(ev.end, addDays(date,1).getTime())
  return `${format.format(new Date(start))} – ${end === addDays(date,1).getTime() ? '24:00' : format.format(new Date(end))}`
}
</script>

<template>
  <main class="week-view card">
    <div class="week-top"><div><h2>一周安排</h2><p>截止任务与日程分别显示，点击任一天查看日视图。</p></div><div class="legend"><i></i> 日程 <span class="legend-ring"></span> 待办</div></div>
    <div class="week-scroll"><div class="week-grid">
      <section v-for="day in week" :key="day.key" class="day-col" :class="{today:day.key===dayKey(today)}">
        <header class="day-head">
          <button class="date-button" @click="emit('pick',day.date)"><span>周{{'日一二三四五六'[day.date.getDay()]}}</span><strong>{{day.date.getDate()}}</strong></button>
          <span v-if="day.key===dayKey(today)" class="today-dot">今天</span>
        </header>
        <div class="week-section">
          <div class="section-title">待办 <button @click="emit('newTodo',day.date)" aria-label="添加当天待办"><Icon name="plus" :size="15"/></button></div>
          <div v-for="ev in day.todos" :key="ev.eventId" class="todo-item" :class="{done:ev.done}" :style="{'--event-color':ev.color || 'var(--blue)'}"><button class="check" :class="{checked:ev.done}" @click="emit('toggle',ev.todoId)" :aria-label="(ev.done?'恢复：':'完成：')+ev.summary"><Icon v-if="ev.done" name="check" :size="12"/></button><button class="todo-label" @click="emit('edit',ev)"><strong>{{ev.summary}}</strong><small>{{ev.todoTime || '全天'}} · 截止</small></button></div>
          <span v-if="!day.todos.length" class="empty-text">无到期任务</span>
        </div>
        <div class="week-section schedule">
          <div class="section-title">日程 <button @click="emit('new',day.date)" aria-label="添加当天日程"><Icon name="plus" :size="15"/></button></div>
          <button v-for="ev in day.allDay" :key="ev.eventId+':'+ev.start" class="event-block" :style="{'--event-color':ev.color || 'var(--blue)'}" @click="emit('edit',ev)"><span>全天</span><strong>{{ev.summary || '未命名'}}</strong></button>
          <button v-for="ev in day.timed" :key="ev.eventId+':'+ev.start" class="event-block" :style="{'--event-color':ev.color || 'var(--blue)'}" @click="emit('edit',ev)"><span>{{eventTime(ev,day.date)}}</span><strong>{{ev.summary || '未命名'}}</strong></button>
          <span v-if="!day.timed.length && !day.allDay.length" class="empty-text">暂无日程</span>
        </div>
      </section>
    </div></div>
  </main>
</template>

<style scoped>
.week-view{padding:20px 16px;border-radius:18px;box-shadow:none;border:1px solid var(--line)}.week-top{display:flex;justify-content:space-between;gap:15px;align-items:center;padding:0 4px 17px}.week-top h2{font-size:20px;font-weight:700}.week-top p{font-size:13px;color:var(--muted);margin-top:4px}.legend{display:flex;gap:6px;align-items:center;white-space:nowrap;font-size:12px;color:var(--muted)}.legend i{background:var(--blue);width:8px;height:8px;border-radius:2px}.legend-ring{border:1.5px solid var(--blue);width:9px;height:9px;border-radius:50%;margin-left:6px}.week-scroll{overflow-x:auto;scroll-snap-type:x proximity;padding-bottom:8px}.week-grid{display:grid;grid-template-columns:repeat(7,minmax(124px,1fr));min-width:868px;border:1px solid var(--sep);border-radius:13px;overflow:hidden}.day-col{min-width:0;display:flex;flex-direction:column;min-height:435px;border-right:1px solid var(--sep);scroll-snap-align:start}.day-col:last-child{border-right:0}.day-col.today{background:color-mix(in srgb,var(--blue-soft) 32%,var(--card))}.day-head{min-height:84px;display:flex;align-items:center;justify-content:space-between;padding:12px 10px;border-bottom:1px solid var(--sep);gap:4px}.date-button{display:flex;flex-direction:column;align-items:flex-start;gap:4px}.date-button span{font-size:13px;color:var(--muted)}.date-button strong{font-size:27px;font-weight:720;letter-spacing:-.04em}.today .date-button strong{color:var(--blue)}.today-dot{color:var(--blue);background:var(--blue-soft);border-radius:5px;font-size:11px;padding:3px 5px}.week-section{padding:10px 8px;display:flex;flex-direction:column;gap:7px}.week-section.schedule{border-top:1px solid var(--sep);flex:1}.section-title{font-size:12px;color:var(--muted);font-weight:650;display:flex;align-items:center;justify-content:space-between;margin-bottom:2px}.section-title button{display:grid;place-items:center;width:23px;height:23px;color:var(--blue);background:var(--fill);border-radius:6px}.todo-item{display:flex;align-items:flex-start;gap:5px;border:1px solid var(--sep);padding:8px 6px;border-radius:8px;background:var(--card)}.check{width:17px;height:17px;border-radius:50%;border:1.5px solid var(--event-color);display:grid;place-items:center;flex:none;margin-top:2px}.check.checked{background:var(--event-color);color:white}.todo-label{min-width:0;text-align:left;display:flex;flex-direction:column;gap:3px;overflow-wrap:anywhere}.todo-label strong{font-size:13px;font-weight:650}.done .todo-label strong{color:var(--muted);text-decoration:line-through}.todo-label small{font-size:11px;color:var(--muted)}.event-block{background:color-mix(in srgb,var(--event-color) 10%,var(--card));border-left:3px solid var(--event-color);padding:8px;border-radius:6px;text-align:left;display:flex;flex-direction:column;gap:3px;overflow-wrap:anywhere}.event-block span{font-size:11px;color:var(--ink2);font-weight:600}.event-block strong{font-size:13px;font-weight:650}.empty-text{font-size:12px;color:var(--muted);padding:9px 1px}.event-block:hover,.todo-item:hover{box-shadow:0 0 0 1px var(--blue)}
@media(max-width:650px){.week-view{padding:14px 10px}.week-top{align-items:flex-start;flex-direction:column;gap:8px}.week-grid{grid-template-columns:repeat(7,156px);min-width:1092px}.day-col{min-height:360px}}
</style>
