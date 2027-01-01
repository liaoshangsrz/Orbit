import { reactive } from 'vue'

export const ui = reactive({ toast: '' })
export const prefs = reactive({ eventDetail: localStorage.getItem('dash.event-detail') === '1' })

export function getLastCalendarId() {
  const v = Number(localStorage.getItem('dash.last-calendar'))
  return Number.isFinite(v) && v > 0 ? v : null
}

export function setLastCalendarId(id) {
  if (id != null) localStorage.setItem('dash.last-calendar', String(id))
}

export function pickDefaultCalendar(calendars) {
  const last = getLastCalendarId()
  const hit = (calendars || []).find((c) => c.id === last)
  return hit ? hit.id : calendars?.[0]?.id ?? null
}

export function setEventDetail(v) {
  prefs.eventDetail = !!v
  localStorage.setItem('dash.event-detail', v ? '1' : '0')
}

let timer = null

export function toast(msg) {
  ui.toast = msg
  clearTimeout(timer)
  timer = setTimeout(() => {
    ui.toast = ''
  }, 2600)
}

export function getThemeMode() {
  return localStorage.getItem('dash.theme') || 'system'
}

export function applyTheme(mode) {
  const m = mode || getThemeMode()
  const dark = m === 'dark' || (m === 'system' && window.matchMedia('(prefers-color-scheme: dark)').matches)
  const tone = dark ? 'dark' : 'light'
  document.documentElement.setAttribute('data-theme', tone)
  document.documentElement.style.colorScheme = tone
  const meta = document.querySelector('meta[name="theme-color"]')
  if (meta) meta.setAttribute('content', dark ? '#000000' : '#f2f2f7')
}

export function setThemeMode(mode) {
  localStorage.setItem('dash.theme', mode)
  applyTheme(mode)
}