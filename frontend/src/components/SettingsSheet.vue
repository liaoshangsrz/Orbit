<script setup>
import { computed, ref, watch } from 'vue'
import { api } from '../api'
import { getThemeMode, setThemeMode, toast, prefs, setEventDetail } from '../ui'
import Sheet from './Sheet.vue'
import Icon from './Icon.vue'

const props = defineProps({
  status: { type: Object, required: true }
})
const emit = defineEmits(['close', 'updated', 'logout'])

const page = ref('root')
const pageTitle = computed(() => ({
  root: '设置',
  icloud: 'iCloud 日历',
  todo: '提醒列表',
  todoEdit: '编辑列表',
  todoNew: '新建列表'
}[page.value] || '设置'))

function goBack() {
  if (page.value === 'todoEdit' || page.value === 'todoNew') {
    page.value = 'todo'
  } else {
    page.value = 'root'
  }
}

const appleId = ref('')
const appPassword = ref('')
const connecting = ref(false)
const error = ref('')
const confirmDisconnect = ref(false)
let confirmTimer = null
const todoServer = ref(location.origin + '/caldav/')
const todoUser = ref('')
const todoPassword = ref('')
const todoConnecting = ref(false)
const todoError = ref('')
const todoConfirm = ref(false)
let todoConfirmTimer = null
const todoList = ref([])
const dragIdx = ref(null)
let dragChanged = false

watch(
  () => props.status.todoCalendars,
  (v) => {
    if (dragIdx.value === null) {
      todoList.value = (v || []).slice()
    }
  },
  { immediate: true, deep: true }
)

function startTodoDrag(e, idx) {
  dragIdx.value = idx
  dragChanged = false
  try {
    e.currentTarget.setPointerCapture(e.pointerId)
  } catch (err) {
    // ignore
  }
}

function moveTodoDrag(e) {
  if (dragIdx.value === null) return
  const rows = Array.from(document.querySelectorAll('.todo-sort-row'))
  if (rows.length < 2) return
  let target = -1
  for (let i = 0; i < rows.length; i++) {
    const r = rows[i].getBoundingClientRect()
    if (e.clientY < r.top + r.height / 2) {
      target = i
      break
    }
  }
  if (target === -1) target = rows.length - 1
  if (target === dragIdx.value) return
  const arr = todoList.value.slice()
  const [moved] = arr.splice(dragIdx.value, 1)
  arr.splice(target, 0, moved)
  todoList.value = arr
  dragIdx.value = target
  dragChanged = true
}

async function endTodoDrag(e) {
  if (dragIdx.value === null) return
  try {
    e.currentTarget.releasePointerCapture(e.pointerId)
  } catch (err) {
    // ignore
  }
  dragIdx.value = null
  if (!dragChanged) return
  dragChanged = false
  try {
    const st = await api('caldav/calendars/order', {
      method: 'POST',
      body: { ids: todoList.value.map((c) => c.id) }
    })
    emit('updated', st)
  } catch (err) {
    todoList.value = (props.status.todoCalendars || []).slice()
    toast(err.message || '排序失败')
  }
}

const theme = ref(getThemeMode())
const themes = [
  { v: 'light', label: '浅色' },
  { v: 'dark', label: '深色' },
  { v: 'system', label: '跟随系统' }
]

async function connect() {
  if (connecting.value) return
  error.value = ''
  if (!appleId.value.trim() || !appPassword.value.trim()) {
    error.value = '请填写 Apple ID 和 App 专用密码'
    return
  }
  connecting.value = true
  try {
    const st = await api('caldav/connect', {
      method: 'POST',
      body: { appleId: appleId.value.trim(), appPassword: appPassword.value }
    })
    appPassword.value = ''
    emit('updated', st)
    toast('已连接 iCloud')
  } catch (e) {
    error.value = e.message || '连接失败'
  } finally {
    connecting.value = false
  }
}

async function syncNow() {
  if (props.status.syncing) return
  try {
    const st = await api('sync', { method: 'POST' })
    emit('updated', st)
  } catch (e) {
    toast(e.message || '同步失败')
  }
}

function disconnect() {
  if (!confirmDisconnect.value) {
    confirmDisconnect.value = true
    clearTimeout(confirmTimer)
    confirmTimer = setTimeout(() => {
      confirmDisconnect.value = false
    }, 3000)
    return
  }
  doDisconnect()
}

async function doDisconnect() {
  try {
    const st = await api('caldav/disconnect', { method: 'POST' })
    confirmDisconnect.value = false
    emit('updated', st)
    toast('已断开连接')
  } catch (e) {
    toast(e.message || '操作失败')
  }
}

async function connectTodo() {
  if (todoConnecting.value) return
  todoError.value = ''
  if (!todoServer.value.trim() || !todoUser.value.trim() || !todoPassword.value.trim()) {
    todoError.value = '请填写服务器地址、用户名和密码'
    return
  }
  todoConnecting.value = true
  try {
    const st = await api('caldav/todo/connect', {
      method: 'POST',
      body: { server: todoServer.value.trim(), username: todoUser.value.trim(), password: todoPassword.value }
    })
    todoPassword.value = ''
    emit('updated', st)
    toast('已连接提醒服务器')
  } catch (e) {
    todoError.value = e.message || '连接失败'
  } finally {
    todoConnecting.value = false
  }
}

function disconnectTodo() {
  if (!todoConfirm.value) {
    todoConfirm.value = true
    clearTimeout(todoConfirmTimer)
    todoConfirmTimer = setTimeout(() => {
      todoConfirm.value = false
    }, 3000)
    return
  }
  doDisconnectTodo()
}

async function doDisconnectTodo() {
  try {
    const st = await api('caldav/todo/disconnect', { method: 'POST' })
    todoConfirm.value = false
    emit('updated', st)
    toast('已断开提醒服务器')
  } catch (e) {
    toast(e.message || '操作失败')
  }
}

async function toggleCal(cal) {
  try {
    const st = await api(`caldav/calendars/${cal.id}/visible`, {
      method: 'POST',
      body: { visible: !cal.visible }
    })
    emit('updated', st)
  } catch (e) {
    toast(e.message || '操作失败')
  }
}

const palette = ['#FF9500', '#FF3B30', '#FFCC00', '#34C759', '#3B6EF5', '#AF52DE', '#A2845E', '#64D2FF']
const showAdd = ref(false)
const newName = ref('')
const newColor = ref(palette[4])
const creating = ref(false)
const deletingId = ref(null)
let deleteTimer = null

async function createCal() {
  if (creating.value) return
  const name = newName.value.trim()
  if (!name) {
    toast('请输入日历名称')
    return
  }
  creating.value = true
  try {
    const st = await api('caldav/calendars', {
      method: 'POST',
      body: { name, color: newColor.value }
    })
    showAdd.value = false
    newName.value = ''
    emit('updated', st)
    toast('已创建日历')
  } catch (e) {
    toast(e.message || '创建失败')
  } finally {
    creating.value = false
  }
}

async function deleteCal(cal) {
  if (deletingId.value !== cal.id) {
    deletingId.value = cal.id
    clearTimeout(deleteTimer)
    deleteTimer = setTimeout(() => { deletingId.value = null }, 3000)
    return
  }
  deletingId.value = null
  try {
    const st = await api(`caldav/calendars/${cal.id}`, { method: 'DELETE' })
    emit('updated', st)
    toast('已删除日历')
  } catch (e) {
    toast(e.message || '删除失败')
  }
}

const editId = ref(null)
const editName = ref('')
const editColor = ref(palette[4])
const editSaving = ref(false)
const editDeleting = ref(false)
let editDeleteTimer = null

function openEdit(c) {
  editId.value = c.id
  editName.value = c.name
  editColor.value = c.color || palette[4]
  editDeleting.value = false
  page.value = 'todoEdit'
}

async function saveEdit() {
  if (editSaving.value) return
  const name = editName.value.trim()
  if (!name) {
    toast('请输入列表名称')
    return
  }
  editSaving.value = true
  try {
    const st = await api(`caldav/calendars/${editId.value}`, {
      method: 'PATCH',
      body: { name, color: editColor.value }
    })
    emit('updated', st)
    toast('已保存')
    page.value = 'todo'
  } catch (e) {
    toast(e.message || '保存失败')
  } finally {
    editSaving.value = false
  }
}

async function deleteEdit() {
  if (!editDeleting.value) {
    editDeleting.value = true
    clearTimeout(editDeleteTimer)
    editDeleteTimer = setTimeout(() => { editDeleting.value = false }, 3000)
    return
  }
  editDeleting.value = false
  try {
    const st = await api(`caldav/calendars/${editId.value}`, { method: 'DELETE' })
    emit('updated', st)
    toast('已删除列表')
    page.value = 'todo'
  } catch (e) {
    toast(e.message || '删除失败')
  }
}

const todoNewName = ref('')
const todoNewColor = ref(palette[4])
const todoCreating = ref(false)

function openTodoNew() {
  todoNewName.value = ''
  todoNewColor.value = palette[4]
  page.value = 'todoNew'
}

async function createTodoList() {
  if (todoCreating.value) return
  const name = todoNewName.value.trim()
  if (!name) {
    toast('请输入列表名称')
    return
  }
  todoCreating.value = true
  try {
    const st = await api('caldav/calendars', {
      method: 'POST',
      body: { name, color: todoNewColor.value, kind: 'todo' }
    })
    emit('updated', st)
    toast('已创建列表')
    page.value = 'todo'
  } catch (e) {
    toast(e.message || '创建失败')
  } finally {
    todoCreating.value = false
  }
}

async function logout() {
  try {
    await api('auth/logout', { method: 'POST' })
  } catch (e) {
    // ignore
  }
  emit('logout')
}

function pickTheme(m) {
  theme.value = m
  setThemeMode(m)
}

function fmtTime(ms) {
  const d = new Date(ms)
  const now = new Date()
  const hm = `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`
  if (d.toDateString() === now.toDateString()) return `今天 ${hm}`
  return `${d.getMonth() + 1}月${d.getDate()}日 ${hm}`
}
</script>

<template>
  <Sheet :title="pageTitle" :back="page !== 'root'" @back="goBack" @close="emit('close')">
    <template v-if="page === 'root'">
      <div class="group menu-group">
        <button class="row menu-row" @click="page = 'icloud'">
          <span class="row-label">iCloud 日历</span>
          <span class="row-actions">
            <span class="row-val">{{ status.connected ? status.appleId : '未连接' }}</span>
            <Icon name="chevron-right" :size="16" />
          </span>
        </button>
        <button class="row menu-row" @click="page = 'todo'">
          <span class="row-label">提醒列表</span>
          <span class="row-actions">
            <span class="row-val">{{ status.todoConnected ? `${(status.todoCalendars || []).length} 个列表` : '未连接' }}</span>
            <Icon name="chevron-right" :size="16" />
          </span>
        </button>
      </div>

      <div class="sec-label">日程</div>
      <div class="group detail-group">
        <div class="row">
          <span class="row-label">显示详细信息</span>
          <button
            class="switch"
            :class="{ on: prefs.eventDetail }"
            @click="setEventDetail(!prefs.eventDetail)"
            aria-label="显示详细信息"
          ></button>
        </div>
      </div>

      <div class="sec-label">外观</div>
      <div class="segmented">
        <button
          v-for="t in themes"
          :key="t.v"
          class="seg"
          :class="{ on: theme === t.v }"
          @click="pickTheme(t.v)"
        >{{ t.label }}</button>
      </div>

      <button class="btn-ghost logout" @click="logout">退出登录</button>
    </template>

    <template v-else-if="page === 'icloud'">
      <template v-if="!status.connected">
        <div class="group">
          <label class="row">
            <input
              class="row-input left"
              v-model="appleId"
              placeholder="Apple ID"
              type="email"
              autocomplete="username"
              autocapitalize="off"
              spellcheck="false"
            />
          </label>
          <label class="row">
            <input
              class="row-input left"
              v-model="appPassword"
              placeholder="App 专用密码"
              type="password"
              autocomplete="off"
              spellcheck="false"
            />
          </label>
        </div>
        <div v-if="error" class="form-error">{{ error }}</div>
        <button class="btn-primary" :disabled="connecting" @click="connect">
          {{ connecting ? '连接中…' : '连接' }}
        </button>
      </template>

      <template v-else>
        <div class="group">
          <div class="row">
            <span class="row-label">账号</span>
            <span class="row-val">{{ status.appleId }}</span>
          </div>
          <div class="row">
            <span class="row-label">状态</span>
            <span class="row-val" :class="{ err: !!status.lastError }">
              {{ status.syncing ? '同步中…' : status.lastError || (status.lastSyncAt ? `已同步 ${fmtTime(status.lastSyncAt)}` : '等待同步') }}
            </span>
          </div>
        </div>
        <div class="btn-row">
          <button class="btn-ghost" :disabled="status.syncing" @click="syncNow">立即同步</button>
          <button class="btn-ghost danger" @click="disconnect">{{ confirmDisconnect ? '确认断开' : '断开连接' }}</button>
        </div>
        <div v-if="status.calendars && status.calendars.length" class="group">
          <div v-for="c in status.calendars" :key="c.id" class="row">
            <span class="cal-name"><i :style="{ background: c.color }"></i>{{ c.name }}</span>
            <span class="row-actions">
              <button
                class="del-mini"
                :class="{ warn: deletingId === c.id }"
                @click="deleteCal(c)"
                :aria-label="`删除 ${c.name}`"
              >
                <Icon name="trash" :size="17" />
              </button>
              <button class="switch" :class="{ on: c.visible }" @click="toggleCal(c)" :aria-label="c.name"></button>
            </span>
          </div>
        </div>

        <button class="btn-ghost add-cal" @click="showAdd = !showAdd">
          <Icon name="plus" :size="16" />添加日历
        </button>

        <div v-if="showAdd" class="group add-form">
          <label class="row">
            <span class="row-label">名称</span>
            <input class="row-input left" v-model="newName" placeholder="日历名称" maxlength="64" />
          </label>
          <div class="row col">
            <span class="row-label">颜色</span>
            <div class="swatches">
              <button
                v-for="col in palette"
                :key="col"
                class="swatch"
                :class="{ on: newColor === col }"
                :style="{ background: col }"
                @click="newColor = col"
                :aria-label="col"
              ></button>
            </div>
          </div>
          <button class="btn-primary" :disabled="creating" @click="createCal">{{ creating ? '创建中…' : '创建日历' }}</button>
        </div>
      </template>
    </template>

    <template v-else-if="page === 'todo'">
      <template v-if="!status.todoConnected">
        <div class="group">
          <label class="row">
            <input
              class="row-input left"
              v-model="todoServer"
              placeholder="服务器地址"
              type="url"
              autocapitalize="off"
              spellcheck="false"
            />
          </label>
          <label class="row">
            <input
              class="row-input left"
              v-model="todoUser"
              placeholder="用户名"
              autocomplete="username"
              autocapitalize="off"
              spellcheck="false"
            />
          </label>
          <label class="row">
            <input
              class="row-input left"
              v-model="todoPassword"
              placeholder="密码"
              type="password"
              autocomplete="off"
              spellcheck="false"
            />
          </label>
        </div>
        <div v-if="todoError" class="form-error">{{ todoError }}</div>
        <button class="btn-primary todo-connect" :disabled="todoConnecting" @click="connectTodo">
          {{ todoConnecting ? '连接中…' : '连接提醒服务器' }}
        </button>
      </template>
      <template v-else>
        <div class="group">
          <div class="row">
            <span class="row-label">服务器</span>
            <span class="row-val">{{ status.todoServer }}</span>
          </div>
          <div class="row">
            <span class="row-label">账号</span>
            <span class="row-val">{{ status.todoUser }}</span>
          </div>
          <div class="row">
            <span class="row-label">状态</span>
            <span class="row-val" :class="{ err: !!status.todoLastError }">
              {{ status.syncing ? '同步中…' : status.todoLastError || '已连接' }}
            </span>
          </div>
        </div>
        <div v-if="todoList.length" class="group todo-list-group">
          <div
            v-for="(c, i) in todoList"
            :key="c.id"
            class="row todo-sort-row"
            :class="{ dragging: dragIdx === i }"
          >
            <button
              class="drag-handle"
              @pointerdown.prevent="startTodoDrag($event, i)"
              @pointermove="moveTodoDrag"
              @pointerup="endTodoDrag"
              @pointercancel="endTodoDrag"
              :aria-label="`拖动排序 ${c.name}`"
            >
              <Icon name="grip" :size="18" />
            </button>
            <span class="cal-name">
              <i :style="{ background: c.color }"></i>
              <span class="cal-name-text">{{ c.name }}</span>
              <button class="i-btn" @click.stop="openEdit(c)" :aria-label="`编辑 ${c.name}`">i</button>
            </span>
            <span class="row-actions">
              <button class="switch" :class="{ on: c.visible }" @click="toggleCal(c)" :aria-label="c.name"></button>
            </span>
          </div>
        </div>
        <button class="btn-ghost add-cal" @click="openTodoNew">
          <Icon name="plus" :size="16" />添加列表
        </button>
        <button class="btn-ghost danger todo-disconnect" @click="disconnectTodo">
          {{ todoConfirm ? '确认断开' : '断开提醒服务器' }}
        </button>
      </template>
    </template>

    <template v-else-if="page === 'todoEdit'">
      <div class="group">
        <label class="row">
          <span class="row-label">名称</span>
          <input class="row-input left" v-model="editName" placeholder="列表名称" maxlength="100" />
        </label>
        <div class="row col">
          <span class="row-label">颜色</span>
          <div class="swatches">
            <button
              v-for="col in palette"
              :key="col"
              class="swatch"
              :class="{ on: editColor === col }"
              :style="{ background: col }"
              @click="editColor = col"
              :aria-label="col"
            ></button>
          </div>
        </div>
      </div>
      <button class="btn-primary" :disabled="editSaving" @click="saveEdit">
        {{ editSaving ? '保存中…' : '保存修改' }}
      </button>
      <button class="btn-ghost danger page-danger" @click="deleteEdit">
        {{ editDeleting ? '确认删除' : '删除列表' }}
      </button>
    </template>

    <template v-else-if="page === 'todoNew'">
      <div class="group">
        <label class="row">
          <span class="row-label">名称</span>
          <input class="row-input left" v-model="todoNewName" placeholder="列表名称" maxlength="100" />
        </label>
        <div class="row col">
          <span class="row-label">颜色</span>
          <div class="swatches">
            <button
              v-for="col in palette"
              :key="col"
              class="swatch"
              :class="{ on: todoNewColor === col }"
              :style="{ background: col }"
              @click="todoNewColor = col"
              :aria-label="col"
            ></button>
          </div>
        </div>
      </div>
      <button class="btn-primary" :disabled="todoCreating" @click="createTodoList">
        {{ todoCreating ? '创建中…' : '创建列表' }}
      </button>
    </template>
  </Sheet>
</template>

<style scoped>
.sec-label {
  font-size: 13px;
  font-weight: 600;
  color: var(--muted);
  margin: 6px 4px 8px;
}

.row-input.left {
  text-align: left;
}

.row-val {
  font-size: 14px;
  color: var(--muted);
  text-align: right;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 62vw;
}

.row-val.err {
  color: var(--red);
}

.menu-group {
  margin-bottom: 18px;
}

.menu-row {
  width: 100%;
  text-align: left;
  cursor: pointer;
}

.menu-row .row-actions {
  color: var(--muted);
}

.btn-row {
  display: flex;
  gap: 10px;
  margin-bottom: 14px;
}

.btn-row .btn-ghost {
  flex: 1;
  height: 44px;
}

.danger {
  color: var(--red);
}

.cal-name {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 15px;
  min-width: 0;
}

.cal-name i {
  width: 10px;
  height: 10px;
  border-radius: 50%;
  display: block;
  flex: none;
}

.cal-name-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.i-btn {
  width: 20px;
  height: 20px;
  border-radius: 50%;
  border: 1.5px solid var(--muted);
  color: var(--muted);
  font-size: 12px;
  font-weight: 700;
  line-height: 1;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: none;
  font-family: Georgia, serif;
}

.i-btn:active {
  background: var(--fill);
}

.segmented {
  display: flex;
  gap: 4px;
  padding: 4px;
  background: var(--fill);
  border-radius: 999px;
  margin-bottom: 18px;
}

.seg {
  flex: 1;
  padding: 9px 0;
  border-radius: 999px;
  font-size: 14px;
  font-weight: 600;
  color: var(--muted);
  letter-spacing: -0.01em;
  transition: background 0.18s ease, color 0.18s ease;
}

.seg.on {
  background: var(--card);
  color: var(--ink);
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.08);
}

[data-theme="dark"] .seg.on {
  background: #48484a;
  box-shadow: none;
}

.row-actions {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  flex: none;
}

.del-mini {
  width: 34px;
  height: 34px;
  border-radius: 50%;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: var(--muted);
  transition: color 0.15s ease, background 0.15s ease;
}

.del-mini:active {
  background: var(--fill);
}

.del-mini.warn {
  color: var(--red);
  background: var(--red-soft);
}

.add-cal {
  width: 100%;
  margin: 2px 0 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
}

.add-form {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.row.col {
  flex-direction: column;
  align-items: stretch;
  gap: 10px;
  padding: 10px 0;
}

.swatches {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
}

.swatch {
  width: 26px;
  height: 26px;
  border-radius: 50%;
  position: relative;
  transition: transform 0.15s ease;
}

.swatch:active {
  transform: scale(0.92);
}

.swatch.on::after {
  content: "";
  position: absolute;
  inset: -5px;
  border-radius: 50%;
  border: 2px solid var(--ink);
  opacity: 0.35;
}

.todo-sort-row {
  position: relative;
  transition: background 0.15s ease;
}

.todo-sort-row.dragging {
  background: var(--fill);
  border-radius: 12px;
  z-index: 2;
}

.todo-sort-row .cal-name {
  flex: 1;
  min-width: 0;
  margin-left: 4px;
}

.drag-handle {
  width: 32px;
  height: 36px;
  margin-left: -8px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: var(--muted);
  cursor: grab;
  touch-action: none;
  flex: none;
}

.drag-handle:active {
  cursor: grabbing;
}

.todo-connect {
  margin-bottom: 18px;
}

.todo-disconnect {
  width: 100%;
  height: 44px;
  margin-bottom: 18px;
}

.detail-group {
  margin-bottom: 18px;
}

.logout {
  width: 100%;
  height: 46px;
  color: var(--red);
  background: var(--red-soft);
}

.page-danger {
  width: 100%;
  height: 44px;
  margin-top: 12px;
}
</style>
