<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { prefs } from '../ui'

const props = defineProps({
  events: { type: Array, default: () => [] },
  selected: { type: Date, required: true }
})
const emit = defineEmits(['edit', 'new', 'move'])

const SLOTS = 48
const pad = (n) => String(n).padStart(2, '0')
function dayKey(d) {
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}
function hhmm(min) {
  const m = Math.max(0, Math.min(1440, Math.round(min)))
  return `${pad(Math.floor(m / 60))}:${pad(m % 60)}`
}
const selKey = computed(() => dayKey(props.selected))

const isMobile = ref(window.innerWidth <= 860)
const HH = computed(() => (isMobile.value ? 46 : 56))
const PPM = computed(() => HH.value / 60)
const SLOT_PX = computed(() => HH.value / 2)

function onResize() {
  isMobile.value = window.innerWidth <= 860
}

const allDay = computed(() =>
  props.events.filter((ev) => ev.allDay && dayKey(new Date(ev.allDayStart)) <= selKey.value && dayKey(new Date(ev.allDayEnd)) > selKey.value)
)

const blocks = computed(() => {
  const list = props.events
    .filter((ev) => !ev.allDay && dayKey(new Date(ev.start)) === selKey.value)
    .slice()
    .sort((a, b) => a.start - b.start)
  return list.map((ev) => {
    const s = new Date(ev.start)
    const e = new Date(ev.end)
    const startMin = s.getHours() * 60 + s.getMinutes()
    const sameDay = dayKey(e) === selKey.value
    let endMin = sameDay ? e.getHours() * 60 + e.getMinutes() : 1440
    if (endMin <= startMin) endMin = Math.min(1440, startMin + 30)
    const durMin = Math.max(endMin - startMin, 20)
    return {
      ev,
      key: `${ev.eventId}:${ev.start}`,
      startMin,
      endMin,
      durMin,
      time: hhmm(startMin),
      movable: !ev.recurring && !ev.recurrenceId
    }
  })
})

function blockByKey(key) {
  return blocks.value.find((b) => b.key === key)
}

const nowLine = computed(() => {
  if (selKey.value !== dayKey(new Date())) return null
  const n = new Date()
  return (n.getHours() * 60 + n.getMinutes()) * PPM.value
})

const box = ref(null)
const gridEl = ref(null)
const sel = ref(null)
const moving = ref(null)

function scrollToDefault() {
  if (!box.value) return
  const target = nowLine.value != null ? nowLine.value - 60 : 7 * HH.value
  box.value.scrollTop = Math.max(0, target)
}

function slotLabel(i) {
  const m = i * 30
  return `${pad(Math.floor(m / 60))}:${pad(m % 60)}`
}

function slotAt(clientY) {
  const rect = gridEl.value.getBoundingClientRect()
  const minutes = (clientY - rect.top) / PPM.value
  return Math.max(0, Math.min(SLOTS - 1, Math.floor(minutes / 30)))
}

function oneLine(s) {
  return String(s || '').replace(/\s+/g, ' ').trim()
}

function emitRange(a, b) {
  const base = new Date(props.selected.getFullYear(), props.selected.getMonth(), props.selected.getDate())
  emit('new', {
    start: base.getTime() + a * 30 * 60000,
    end: base.getTime() + b * 30 * 60000
  })
}

function clampDelta(b, rawY, startY) {
  const d = Math.round((rawY - startY) / PPM.value / 5) * 5
  return Math.max(-b.startMin, Math.min(1440 - b.endMin, d))
}

function timeText(b) {
  const mv = moving.value
  if (mv && mv.key === b.key) {
    return `${hhmm(b.startMin + mv.deltaMin)}–${hhmm(b.endMin + mv.deltaMin)}`
  }
  return b.time
}

function blockStyle(b) {
  const mv = moving.value && moving.value.key === b.key ? moving.value.deltaMin : 0
  return {
    top: `${(b.startMin + mv) * PPM.value}px`,
    height: `${Math.max(b.durMin * PPM.value, 22)}px`,
    '--c': b.ev.color || '#3B6EF5'
  }
}

/* ---------- mouse / pen ---------- */
let mouse = null
let justDragged = false

function addMouseWin() {
  window.addEventListener('pointermove', onPointerMove)
  window.addEventListener('pointerup', onPointerUp)
  window.addEventListener('pointercancel', onPointerCancel)
}

function removeMouseWin() {
  window.removeEventListener('pointermove', onPointerMove)
  window.removeEventListener('pointerup', onPointerUp)
  window.removeEventListener('pointercancel', onPointerCancel)
}

function onPointerDown(e) {
  if (e.pointerType === 'touch') return
  if (e.button != null && e.button !== 0) return
  const blkEl = e.target.closest('.blk')
  if (blkEl) {
    const b = blockByKey(blkEl.dataset.key)
    if (!b || !b.movable) return
    mouse = { mode: 'move', key: b.key, b, startY: e.clientY, moved: false }
    e.preventDefault()
    addMouseWin()
    return
  }
  const s = slotAt(e.clientY)
  mouse = { mode: 'range', anchor: s, startY: e.clientY, moved: false }
  sel.value = { a: s, b: s + 1 }
  e.preventDefault()
  addMouseWin()
}

function onPointerMove(e) {
  if (!mouse) return
  const dy = e.clientY - mouse.startY
  if (mouse.mode === 'range') {
    if (Math.abs(dy) > 3) mouse.moved = true
    const s = slotAt(e.clientY)
    sel.value = { a: Math.min(mouse.anchor, s), b: Math.max(mouse.anchor, s) + 1 }
  } else {
    if (!mouse.moved && Math.abs(dy) < 4) return
    mouse.moved = true
    moving.value = { key: mouse.key, deltaMin: clampDelta(mouse.b, e.clientY, mouse.startY) }
  }
}

function onPointerUp() {
  removeMouseWin()
  const m = mouse
  mouse = null
  if (!m) return
  if (m.mode === 'range') {
    let a
    let b
    const s = sel.value
    if (m.moved && s) {
      a = s.a
      b = s.b
    } else {
      a = m.anchor
      b = Math.min(SLOTS, a + 2)
    }
    sel.value = null
    emitRange(a, b)
  } else {
    const mv = moving.value
    moving.value = null
    if (m.moved && mv && mv.deltaMin !== 0) {
      justDragged = true
      setTimeout(() => {
        justDragged = false
      }, 80)
      emit('move', {
        ev: m.b.ev,
        start: m.b.ev.start + mv.deltaMin * 60000,
        end: m.b.ev.end + mv.deltaMin * 60000
      })
    }
  }
}

function onPointerCancel() {
  removeMouseWin()
  mouse = null
  sel.value = null
  moving.value = null
}

function onBlkClick(b) {
  if (justDragged) return
  emit('edit', b.ev)
}

/* ---------- touch: 长按后才进入选择 / 拖动 ---------- */
const LONG_PRESS = 380
let touch = null

function armFeedback() {
  if (navigator.vibrate) {
    try {
      navigator.vibrate(12)
    } catch (e) {
      // ignore
    }
  }
}

function onTouchStart(e) {
  if (e.touches.length > 1) {
    cancelTouch()
    return
  }
  const t = e.touches[0]
  const blkEl = e.target.closest('.blk')
  if (blkEl) {
    const b = blockByKey(blkEl.dataset.key)
    if (!b || !b.movable) {
      touch = null
      return
    }
    touch = { mode: 'move', b, startY: t.clientY, startX: t.clientX, armed: false, moved: false, timer: 0 }
  } else {
    touch = { mode: 'range', anchor: slotAt(t.clientY), startY: t.clientY, startX: t.clientX, armed: false, moved: false, timer: 0 }
  }
  touch.timer = setTimeout(() => {
    if (!touch) return
    touch.armed = true
    armFeedback()
    if (touch.mode === 'range') {
      sel.value = { a: touch.anchor, b: touch.anchor + 1 }
    }
  }, LONG_PRESS)
}

function onTouchMove(e) {
  if (!touch) return
  const t = e.touches[0]
  if (!touch.armed) {
    if (Math.abs(t.clientY - touch.startY) > 8 || Math.abs(t.clientX - touch.startX) > 8) {
      clearTimeout(touch.timer)
      touch = null
    }
    return
  }
  if (e.cancelable) e.preventDefault()
  if (touch.mode === 'range') {
    touch.moved = true
    const s = slotAt(t.clientY)
    sel.value = { a: Math.min(touch.anchor, s), b: Math.max(touch.anchor, s) + 1 }
  } else {
    touch.moved = true
    moving.value = { key: touch.b.key, deltaMin: clampDelta(touch.b, t.clientY, touch.startY) }
  }
}

function onTouchEnd() {
  if (!touch) return
  clearTimeout(touch.timer)
  const t = touch
  touch = null
  if (t.mode === 'range') {
    if (t.armed || !t.moved) {
      let a
      let b
      const s = sel.value
      if (t.armed && t.moved && s) {
        a = s.a
        b = s.b
      } else {
        a = t.anchor
        b = Math.min(SLOTS, a + 2)
      }
      sel.value = null
      emitRange(a, b)
    }
  } else {
    const mv = moving.value
    moving.value = null
    if (t.armed) {
      justDragged = true
      setTimeout(() => {
        justDragged = false
      }, 350)
      if (t.moved && mv && mv.deltaMin !== 0) {
        emit('move', {
          ev: t.b.ev,
          start: t.b.ev.start + mv.deltaMin * 60000,
          end: t.b.ev.end + mv.deltaMin * 60000
        })
      } else if (!t.moved) {
        emit('edit', t.b.ev)
      }
    }
  }
}

function onTouchCancel() {
  cancelTouch()
}

function cancelTouch() {
  if (touch) clearTimeout(touch.timer)
  touch = null
  sel.value = null
  moving.value = null
}

onMounted(() => {
  scrollToDefault()
  window.addEventListener('resize', onResize)
  const el = gridEl.value
  if (el) {
    el.addEventListener('touchstart', onTouchStart, { passive: true })
    el.addEventListener('touchmove', onTouchMove, { passive: false })
    el.addEventListener('touchend', onTouchEnd)
    el.addEventListener('touchcancel', onTouchCancel)
  }
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', onResize)
  removeMouseWin()
  const el = gridEl.value
  if (el) {
    el.removeEventListener('touchstart', onTouchStart)
    el.removeEventListener('touchmove', onTouchMove)
    el.removeEventListener('touchend', onTouchEnd)
    el.removeEventListener('touchcancel', onTouchCancel)
  }
})

watch(selKey, () => {
  onPointerCancel()
  cancelTouch()
  nextTick(scrollToDefault)
})

watch(() => props.events, () => {
  sel.value = null
  moving.value = null
})
</script>

<template>
  <div class="day-wrap card">
    <div v-if="allDay.length" class="all-day">
      <button
        v-for="ev in allDay"
        :key="ev.eventId"
        class="ad"
        :style="{ '--c': ev.color || '#3B6EF5' }"
        @click="emit('edit', ev)"
      >
        <i></i>{{ ev.summary || '未命名' }}
      </button>
    </div>

    <div class="tl" ref="box" :style="{ '--hh': HH + 'px' }">
      <div class="hours">
        <span v-for="h in 24" :key="h" class="h-label">{{ pad(h - 1) }}:00</span>
      </div>
      <div class="lines">
        <div v-for="h in 24" :key="h" class="line"></div>
      </div>
      <div class="blocks" ref="gridEl" @pointerdown="onPointerDown">
        <button
          v-for="b in blocks"
          :key="b.key"
          class="blk"
          :class="{ dragging: moving && moving.key === b.key, locked: !b.movable }"
          :data-key="b.key"
          :style="blockStyle(b)"
          @click="onBlkClick(b)"
        >
          <span class="b-title">{{ b.ev.summary || '未命名' }}</span>
          <span class="b-time">{{ timeText(b) }}</span>
          <span v-if="prefs.eventDetail && b.ev.location" class="b-loc">{{ b.ev.location }}</span>
          <span v-if="prefs.eventDetail && b.ev.description" class="b-desc">{{ oneLine(b.ev.description) }}</span>
        </button>
        <div
          v-if="sel"
          class="sel"
          :style="{ top: `${sel.a * SLOT_PX}px`, height: `${(sel.b - sel.a) * SLOT_PX - 2}px` }"
        >
          <span>{{ slotLabel(sel.a) }} – {{ slotLabel(sel.b) }}</span>
        </div>
        <div v-if="nowLine != null" class="now" :style="{ top: `${nowLine}px` }"></div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.day-wrap {
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.all-day {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  padding: 14px 18px 10px;
  border-bottom: 1px solid var(--sep);
  flex: none;
}

.ad {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  padding: 7px 12px;
  border-radius: 12px;
  background: color-mix(in srgb, var(--c) 12%, var(--fill));
  color: var(--ink);
  font-size: 13px;
  font-weight: 600;
  max-width: 100%;
}

.ad i {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--c);
  flex: none;
}

.tl {
  position: relative;
  height: calc(24 * var(--hh));
  max-height: calc(100vh - 300px);
  overflow-y: auto;
  padding-bottom: 40px;
  -webkit-overflow-scrolling: touch;
}

.hours {
  position: absolute;
  left: 0;
  top: 0;
  width: 52px;
}

.h-label {
  display: block;
  height: var(--hh);
  padding-right: 8px;
  text-align: right;
  font-size: 11px;
  color: var(--muted);
  font-variant-numeric: tabular-nums;
  line-height: 20px;
}

.lines {
  position: absolute;
  left: 52px;
  right: 0;
  top: 0;
  pointer-events: none;
}

.line {
  height: var(--hh);
  border-bottom: 1px solid var(--sep);
}

.blocks {
  position: absolute;
  left: 52px;
  right: 0;
  top: 0;
  height: calc(24 * var(--hh));
  cursor: crosshair;
  touch-action: pan-y;
  user-select: none;
  -webkit-user-select: none;
}

.blk {
  position: absolute;
  left: 6px;
  right: 6px;
  border-radius: 12px;
  padding: 6px 10px 6px 12px;
  text-align: left;
  background: color-mix(in srgb, var(--c) 15%, var(--card));
  border-left: 3px solid var(--c);
  overflow: hidden;
  display: flex;
  flex-direction: column;
  gap: 1px;
  z-index: 2;
  cursor: grab;
}

.blk.locked {
  cursor: pointer;
}

.blk.dragging {
  z-index: 8;
  cursor: grabbing;
  box-shadow: 0 12px 26px rgba(0, 0, 0, 0.18);
  background: color-mix(in srgb, var(--c) 24%, var(--card));
}

.b-title {
  font-size: 13px;
  font-weight: 650;
  letter-spacing: -0.01em;
  color: color-mix(in srgb, var(--c) 35%, var(--ink));
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.b-time {
  font-size: 11px;
  color: color-mix(in srgb, var(--c) 45%, var(--ink2));
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.b-loc,
.b-desc {
  font-size: 11px;
  color: color-mix(in srgb, var(--c) 30%, var(--muted));
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.sel {
  position: absolute;
  left: 6px;
  right: 6px;
  border-radius: 12px;
  background: color-mix(in srgb, var(--blue) 18%, transparent);
  border: 1.5px solid var(--blue);
  padding: 5px 10px;
  pointer-events: none;
  z-index: 6;
  overflow: hidden;
}

.sel span {
  font-size: 12px;
  font-weight: 700;
  color: var(--blue-deep);
  font-variant-numeric: tabular-nums;
}

.now {
  position: absolute;
  left: 0;
  right: 0;
  height: 2px;
  background: var(--red);
  z-index: 3;
  pointer-events: none;
}

.now::before {
  content: "";
  position: absolute;
  left: -5px;
  top: -4px;
  width: 10px;
  height: 10px;
  border-radius: 50%;
  background: var(--red);
}

@media (max-width: 860px) {
  .day-wrap {
    height: calc(100dvh - 132px - env(safe-area-inset-bottom, 0px));
    min-height: 280px;
  }

  .tl {
    flex: 1;
    height: auto;
    max-height: none;
    min-height: 0;
    padding-bottom: 20px;
  }

  .all-day {
    padding: 10px 14px 8px;
  }

  .blk {
    padding: 5px 10px 5px 11px;
  }

  .b-title {
    font-size: 12.5px;
  }

  .b-time,
  .b-loc,
  .b-desc {
    font-size: 10.5px;
  }
}
</style>