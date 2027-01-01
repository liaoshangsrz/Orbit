import test from 'node:test'
import assert from 'node:assert/strict'
import { addDays, dayKey, mondayOf, isDateKey, isHighPriority, isOverdue, getTodaySummary, parseTaskLines, eventOnDay } from '../src/planner.js'

const today = new Date(2027, 0, 1)

test('date keys, Monday and year boundary use local date, not UTC', () => {
  assert.equal(dayKey(today), '2027-01-01')
  assert.equal(dayKey(mondayOf(today)), '2026-12-28')
  assert.equal(dayKey(addDays(today, -1)), '2026-12-31')
  assert.equal(dayKey(addDays(today, 31)), '2027-02-01')
  assert.equal(isDateKey('2028-02-29'), true)
  assert.equal(isDateKey('2027-02-29'), false)
})

test('quick add parses relative, explicit, timed and unplanned tasks', () => {
  const parsed = parseTaskLines('复习 Java\n明天 9:30 | 队列 | 编程49\n2027-01-04 | 堆排序\n- 后天｜栈｜备注', '', today)
  assert.deepEqual(parsed.errors, [])
  assert.deepEqual(parsed.rows.map(r=>[r.title,r.dueDate,r.dueTime,r.notes]), [
    ['复习 Java',null,null,''], ['队列','2027-01-02','09:30','编程49'], ['堆排序','2027-01-04',null,''], ['栈','2027-01-03',null,'备注']
  ])
})

test('plain title inherits default date and notes', () => {
  const {rows,errors} = parseTaskLines('链接练习 | 复盘', '2027-01-07', today)
  assert.deepEqual(errors, [])
  assert.equal(rows[0].dueDate, '2027-01-07')
  assert.equal(rows[0].notes, '复盘')
})

test('invalid dates, times, missing titles and large imports are reported', () => {
  assert.equal(parseTaskLines('2027-02-29 | 错误\n明天 24:00 | 错误\n今天 |\n2027-1-01 | 错误', '', today).errors.length,4)
  assert.equal(parseTaskLines('测试', '2027-02-31', today).errors.length,1)
  assert.equal(parseTaskLines(Array.from({length:51},(_,i)=>`任务${i}`).join('\n'), '', today).errors.length,1)
  assert.equal(parseTaskLines('x'.repeat(201), '', today).errors.length,1)
})

test('urgent excludes low, medium, unset and done filtering is separate', () => {
  assert.equal(isHighPriority({priority:1}),true)
  assert.equal(isHighPriority({priority:4}),true)
  assert.equal(isHighPriority({priority:5}),false)
  assert.equal(isHighPriority({priority:9}),false)
  assert.equal(isHighPriority({priority:0}),false)
})

test('today summary keeps overdue separate, counts only due today for progress', () => {
  const tasks=[{id:1,dueDate:'2027-01-01',done:true},{id:2,dueDate:'2027-01-01',done:false},{id:3,dueDate:'2026-12-31',done:false},{id:4,dueDate:'2026-12-31',done:true}, {id:5,dueDate:'2027-01-02',done:false}]
  const summary=getTodaySummary(tasks,'2027-01-01')
  assert.equal(summary.completed,1)
  assert.equal(summary.progress,50)
  assert.deepEqual(summary.pending.map(t=>t.id),[2])
  assert.deepEqual(summary.overdue.map(t=>t.id),[3])
  assert.equal(isOverdue(tasks[3],'2027-01-01'),false)
})

test('overnight and all-day events display on every overlapping day', () => {
  const overnight={start:new Date(2027,0,1,23).getTime(),end:new Date(2027,0,2,1).getTime()}
  assert.equal(eventOnDay(overnight,today),true)
  assert.equal(eventOnDay(overnight,addDays(today,1)),true)
  assert.equal(eventOnDay(overnight,addDays(today,2)),false)
  const all={allDay:true,allDayStart:'2027-01-01',allDayEnd:'2027-01-03'}
  assert.equal(eventOnDay(all,today),true)
  assert.equal(eventOnDay(all,addDays(today,1)),true)
  assert.equal(eventOnDay(all,addDays(today,2)),false)
})
