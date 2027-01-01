<script setup>
import { computed, ref } from 'vue'
import { api } from '../api'
import { parseTaskLines, dayKey } from '../planner'
import Sheet from './Sheet.vue'
import Icon from './Icon.vue'

const props = defineProps({ calendars: Array, defaultDate: String })
const emit = defineEmits(['close', 'changed'])
const calendarId = ref(props.calendars?.[0]?.id ?? null)
const date = ref(props.defaultDate || dayKey(new Date()))
const source = ref('')
const busy = ref(false)
const results = ref([])
const finished = ref(false)
const preview = computed(() => parseTaskLines(source.value, date.value))
const canSave = computed(() => !busy.value && !finished.value && calendarId.value != null && preview.value.rows.length && !preview.value.errors.length)
const success = computed(() => results.value.filter(r=>r.status==='saved').length)
const issues = computed(() => results.value.filter(r=>r.status==='error').length)

async function submit() {
  if (!canSave.value) return
  results.value = preview.value.rows.map(row=>({...row,status:'pending',error:''}))
  busy.value = true
  try {
    for (const row of results.value) {
      row.status = 'saving'
      try {
        await api('todos',{method:'POST',body:{calendarId:calendarId.value,title:row.title,notes:row.notes||null,dueDate:row.dueDate,dueTime:row.dueTime,priority:0,done:false}})
        row.status='saved'
      } catch (e) {
        row.status='error'
        row.error=e.message || '未确认保存结果'
        // Stop on auth loss or connection/server trouble; the remote might have saved the item.
        if (!e.status || e.status===401 || e.status>=500) break
      }
    }
  } finally {
    busy.value=false
    finished.value=true
    emit('changed')
  }
}
function close() { if (!busy.value) emit('close') }
</script>

<template>
  <Sheet title="快速添加任务" @close="close">
    <form class="quick-form" @submit.prevent="submit">
      <div v-if="!calendars?.length" class="quick-warning">尚未连接可用的提醒列表。请在设置中连接提醒服务器。</div>
      <div class="quick-fields">
        <label>目标列表<select v-model="calendarId" :disabled="busy || finished"><option v-for="c in calendars" :key="c.id" :value="c.id">{{c.name}}</option></select></label>
        <label>默认截止日期<input v-model="date" :disabled="busy || finished" type="date"/></label>
      </div>
      <label class="input-label">任务内容<textarea v-model="source" :disabled="busy || finished" rows="6" placeholder="今天 | 复习 Java 快读快写 | 40 分钟&#10;明天 19:00 | 完成模拟栈&#10;2027-01-03 | 学习队列 | 编程49、50&#10;普通任务标题"></textarea></label>
      <p class="quick-hint">每行一项任务。可直接写标题，或使用「日期 时间 | 标题 | 备注」。支持今天、明天、后天及 YYYY-MM-DD；留空默认日期可创建无截止任务。</p>
      <div v-if="preview.errors.length" class="quick-warning"><div v-for="e in preview.errors" :key="e">{{e}}</div></div>
      <section v-if="preview.rows.length || finished" class="preview">
        <div class="preview-head"><strong>{{ finished ? '导入结果' : '任务预览' }}</strong><span>{{finished ? `${success} 项成功 · ${issues} 项未确认` : `${preview.rows.length} 项`}}</span></div>
        <div class="preview-list">
          <div v-for="row in finished || busy ? results : preview.rows" :key="row.line" class="preview-row"><div><strong>{{row.title}}</strong><small>{{row.dueDate || '无日期'}} {{row.dueTime || ''}}<span v-if="row.notes"> · {{row.notes}}</span></small><small v-if="row.error" class="error">{{row.error}}</small></div><span v-if="row.status==='saved'" class="ok"><Icon name="check" :size="16"/> 已保存</span><span v-else-if="row.status==='error'" class="error">未确认</span><span v-else-if="row.status==='saving'">保存中</span><span v-else-if="row.status==='pending'">未提交</span></div>
        </div>
      </section>
      <p v-if="finished && results.some(r=>r.status!=='saved')" class="quick-warning">请先核对列表中已出现的任务，再手动添加剩余项，避免重复导入。</p>
      <button v-if="!finished" type="submit" class="btn-primary" :disabled="!canSave">{{busy ? '正在保存…' : `添加 ${preview.rows.length} 项任务`}}</button>
      <button v-else type="button" class="btn-primary" @click="close">完成</button>
    </form>
  </Sheet>
</template>

<style scoped>
.quick-form{display:flex;flex-direction:column;gap:13px}.quick-fields{display:grid;grid-template-columns:1fr 1fr;gap:12px}.quick-form label{font-size:14px;color:var(--ink2);font-weight:650;display:flex;flex-direction:column;gap:6px}.quick-form select,.quick-form input,.quick-form textarea{background:var(--fill);border:1px solid var(--sep);border-radius:10px;padding:10px 11px;width:100%;font-weight:400;min-width:0;font-size:14px}.quick-form textarea{resize:vertical;min-height:138px;line-height:1.65;white-space:pre-wrap}.quick-form :is(select,input,textarea):focus{border-color:var(--blue);outline:2px solid var(--blue-soft)}.quick-hint{font-size:13px;color:var(--muted);line-height:1.6}.quick-warning{background:var(--red-soft);color:var(--red);font-size:13px;line-height:1.6;padding:10px;border-radius:10px}.preview{border:1px solid var(--sep);border-radius:12px;overflow:hidden}.preview-head{display:flex;justify-content:space-between;align-items:center;background:var(--fill);padding:10px 12px;font-size:14px}.preview-head span{color:var(--muted);font-size:13px}.preview-list{max-height:235px;overflow:auto}.preview-row{display:flex;justify-content:space-between;align-items:center;gap:9px;padding:10px 12px;border-bottom:1px solid var(--sep);font-size:13px}.preview-row:last-child{border-bottom:0}.preview-row>div{min-width:0;flex:1}.preview-row strong,.preview-row small{display:block;overflow-wrap:anywhere}.preview-row small{color:var(--muted);font-size:12px;margin-top:4px}.preview-row .error{color:var(--red)}.preview-row .ok{display:flex;align-items:center;gap:3px;color:var(--green);white-space:nowrap}.btn-primary:disabled{opacity:.5;cursor:not-allowed}@media(max-width:460px){.quick-fields{grid-template-columns:1fr}}
</style>
