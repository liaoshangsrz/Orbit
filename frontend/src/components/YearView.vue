<script setup>
import { computed, nextTick, onMounted, ref, watch } from 'vue'

const props = defineProps({
  year: { type: Number, required: true },
  focusMonth: { type: Number, default: 0 },
  events: { type: Array, default: () => [] },
  selected: { type: Date, required: true }
})
const emit = defineEmits(['pick'])

const pad = (n) => String(n).padStart(2, '0')
function dayKey(d) {
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}
function addDays(d, n) {
  const x = new Date(d)
  x.setDate(x.getDate() + n)
  return x
}

const months = ['1月', '2月', '3月', '4月', '5月', '6月', '7月', '8月', '9月', '10月', '11月', '12月']
const weekdays = ['一', '二', '三', '四', '五', '六', '日']

const dayMap = computed(() => {
  const map = {}
  const push = (key, ev) => {
    if (!map[key]) map[key] = { colors: [], count: 0 }
    map[key].count++
    const c = ev.color || '#3B6EF5'
    if (!map[key].colors.includes(c) && map[key].colors.length < 3) map[key].colors.push(c)
  }
  for (const ev of props.events) {
    if (ev.allDay) {
      let d = new Date(ev.allDayStart + 'T00:00:00')
      const end = new Date(ev.allDayEnd + 'T00:00:00')
      let guard = 0
      while (d < end && guard < 400) {
        push(dayKey(d), ev)
        d = addDays(d, 1)
        guard++
      }
    } else {
      push(dayKey(new Date(ev.start)), ev)
    }
  }
  return map
})

const todayKey = dayKey(new Date())
const selKey = dayKey(props.selected)

const gridEl = ref(null)
function scrollToMonth() {
  nextTick(() => {
    const el = gridEl.value?.children?.[props.focusMonth]
    if (el) el.scrollIntoView({ block: 'start' })
  })
}
onMounted(scrollToMonth)
watch(() => props.focusMonth, scrollToMonth)

const monthsGrid = computed(() => {
  const out = []
  for (let m = 0; m < 12; m++) {
    const first = new Date(props.year, m, 1)
    const lead = (first.getDay() + 6) % 7
    const daysIn = new Date(props.year, m + 1, 0).getDate()
    const cells = []
    for (let i = 0; i < lead; i++) cells.push(null)
    for (let d = 1; d <= daysIn; d++) {
      const date = new Date(props.year, m, d)
      const key = dayKey(date)
      cells.push({
        date,
        day: d,
        key,
        isToday: key === todayKey,
        isSelected: key === selKey,
        colors: dayMap.value[key]?.colors || []
      })
    }
    out.push({ name: months[m], cells })
  }
  return out
})
</script>

<template>
  <div class="year-grid" ref="gridEl">
    <section v-for="m in monthsGrid" :key="m.name" class="card ymonth">
      <div class="y-title">{{ m.name }}</div>
      <div class="y-head">
        <span v-for="w in weekdays" :key="w">{{ w }}</span>
      </div>
      <div class="y-cells">
        <template v-for="(c, i) in m.cells" :key="i">
          <span v-if="!c" class="y-cell empty"></span>
          <button
            v-else
            class="y-cell"
            :class="{ today: c.isToday, sel: c.isSelected }"
            @click="emit('pick', c.date)"
          >
            <span class="y-num">{{ c.day }}</span>
            <span class="y-dots">
              <i v-for="col in c.colors" :key="col" :style="{ background: col }"></i>
            </span>
          </button>
        </template>
      </div>
    </section>
  </div>
</template>

<style scoped>
.year-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 16px;
}

.ymonth {
  padding: 16px 14px 12px;
  scroll-margin-top: 112px;
}

.y-title {
  font-size: 15px;
  font-weight: 700;
  letter-spacing: -0.01em;
  margin: 0 4px 10px;
}

.y-head,
.y-cells {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
}

.y-head span {
  text-align: center;
  font-size: 10px;
  font-weight: 600;
  color: var(--muted);
  padding-bottom: 6px;
}

.y-cell {
  aspect-ratio: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 2px;
  border-radius: 10px;
  transition: background 0.15s ease;
}

.y-cell:hover {
  background: var(--fill);
}

.y-num {
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}

.y-cell.today .y-num {
  color: var(--blue);
  font-weight: 700;
}

.y-cell.sel {
  background: var(--blue);
}

.y-cell.sel .y-num {
  color: #fff;
  font-weight: 700;
}

.y-dots {
  display: flex;
  gap: 2px;
  height: 3px;
}

.y-dots i {
  width: 4px;
  height: 4px;
  border-radius: 50%;
  display: block;
}

.y-cell.sel .y-dots i {
  background: #fff !important;
}

@media (min-width: 1120px) {
  .year-grid {
    grid-template-columns: repeat(4, minmax(0, 1fr));
    gap: 18px;
  }
}

@media (max-width: 860px) {
  .year-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 12px;
  }

  .ymonth {
    scroll-margin-top: 66px;
  }
}
</style>