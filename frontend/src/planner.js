// Shared date and task logic. Date keys represent local calendar dates, not UTC.
export function dayKey(date) {
  const pad = n => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
}

export function addDays(date, n) {
  return new Date(date.getFullYear(), date.getMonth(), date.getDate() + n)
}

export function mondayOf(date) {
  return addDays(date, -((date.getDay() + 6) % 7))
}

export function isDateKey(value) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value || '')) return false
  const [y, m, d] = value.split('-').map(Number)
  return y >= 1000 && dayKey(new Date(y, m - 1, d)) === value
}

export function isHighPriority(task) {
  const priority = Number(task.priority || 0)
  return priority >= 1 && priority <= 4
}

export function isOverdue(task, today = dayKey(new Date())) {
  return !task.done && !!task.dueDate && task.dueDate < today
}

export function getTodaySummary(tasks, today = dayKey(new Date())) {
  const due = tasks.filter(t => t.dueDate === today)
  const completed = due.filter(t => t.done).length
  return {
    due,
    completed,
    pending: due.filter(t => !t.done),
    overdue: tasks.filter(t => isOverdue(t, today)),
    progress: due.length ? Math.round(completed * 100 / due.length) : 0
  }
}

export function compareTasks(a, b) {
  const p = t => Number(t.priority || 0) || 99
  return Number(!!a.done) - Number(!!b.done) ||
    String(a.dueDate || '9999-99-99').localeCompare(b.dueDate || '9999-99-99') ||
    String(a.dueTime || '99:99').localeCompare(b.dueTime || '99:99') ||
    p(a) - p(b) || String(a.title || '').localeCompare(b.title || '', 'zh-CN')
}

// Simple predictable input instead of silently guessing natural-language dates.
// One task per line: date [time] | title | optional note, or just a title.
export function parseTaskLines(text, defaultDate = '', now = new Date()) {
  const rows = [], errors = []
  if (defaultDate && !isDateKey(defaultDate)) return { rows, errors: ['默认日期无效'] }
  const relative = { 今天: 0, 明天: 1, 后天: 2 }
  for (const [i, original] of String(text || '').split(/\r?\n/).entries()) {
    const line = original.trim().replace(/^[-*]\s+/, '')
    if (!line) continue
    const parts = line.split(/[|｜]/).map(s => s.trim())
    let title = parts[0], notes = parts.slice(1).join(' | '), dueDate = defaultDate || null, dueTime = null
    if (parts.length > 1) {
      const datePart = parts[0].match(/^(今天|明天|后天|\d{4}-\d{2}-\d{2})(?:\s+(\d{1,2}:\d{2}))?$/)
      if (datePart) {
        dueDate = Object.hasOwn(relative, datePart[1]) ? dayKey(addDays(now, relative[datePart[1]])) : datePart[1]
        if (!isDateKey(dueDate)) { errors.push(`第 ${i + 1} 行：日期无效`); continue }
        if (datePart[2]) {
          const [h, m] = datePart[2].split(':').map(Number)
          if (h > 23 || m > 59) { errors.push(`第 ${i + 1} 行：时间无效`); continue }
          dueTime = `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}`
        }
        title = parts[1]
        notes = parts.slice(2).join(' | ')
      } else if (/^(?:\d{4}-|今天|明天|后天)/.test(parts[0])) {
        errors.push(`第 ${i + 1} 行：请检查日期格式`); continue
      }
    }
    if (!title) { errors.push(`第 ${i + 1} 行：请输入标题`); continue }
    if (title.length > 200 || notes.length > 2000) { errors.push(`第 ${i + 1} 行：标题或备注过长`); continue }
    rows.push({ line: i + 1, title, notes, dueDate, dueTime })
  }
  if (rows.length > 50) errors.push('每次最多导入 50 条任务')
  return { rows, errors }
}

export function eventOnDay(event, date) {
  const key = dayKey(date)
  if (event.allDay) return event.allDayStart <= key && key < event.allDayEnd
  const start = addDays(date, 0).getTime(), end = addDays(date, 1).getTime()
  return event.start < end && event.end > start
}
