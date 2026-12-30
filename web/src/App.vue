<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { Orbit, RefreshCw, Send, Plus, ListChecks, Activity, BookOpen, Cpu, ChevronRight, Layers, Inbox, X } from 'lucide-vue-next'
import { roles, labels, actions, request, allowed, type Action, type Actor, type Snapshot, type Publication, type Task, type Status } from './api'

const actor = ref<Actor>('author')
const state = ref<Snapshot>()
const publications = ref<Publication[]>()
const busy = ref(false)
const notice = ref('')
const errors = ref<string[]>([])
const tabs = [
  { name: '任务队列', icon: ListChecks }, { name: '发布报告', icon: BookOpen },
  { name: '事件记录', icon: Activity },
]
const tab = ref(0)
const filter = ref<Status | ''>('')
const tasks = computed(() => state.value?.tasks.filter(t => !filter.value || t.status === filter.value) ?? [])
const stages = ['WAITING_REVIEW', 'WAITING_APPROVAL', 'APPROVED', 'PUBLISHED'] as const
const count = (status: Status) => state.value?.tasks.filter(t => t.status === status).length
const display = (value: unknown) => typeof value === 'string' ? value : JSON.stringify(value, null, 2) ?? '—'
function time(value: string) {
  if (value == null) return '—'
  const date = new Date(value)
  return isNaN(date.valueOf()) ? value : date.toLocaleString('zh-CN', {hour12: false})
}
const message = (err: unknown) => err instanceof Error ? err.message : '请求失败，请刷新重试'
async function load() {
  await Promise.all([
    request<Snapshot>(actor.value, 'state').then(data => {
      if (data.actor !== actor.value || ![data.tasks, data.events, data.agents].every(Array.isArray)) {
        throw new Error('角色或数据结构不匹配')
      }
      state.value = data
    }).catch(err => {
      state.value = undefined
      errors.value.push(`任务状态加载失败 · ${message(err)}`)
    }),
    request<Publication[]>(actor.value, 'publications').then(data => {
      if (!Array.isArray(data)) throw new Error('报告格式错误')
      publications.value = data
    }).catch(err => {
      publications.value = undefined
      errors.value.push(`发布报告加载失败 · ${message(err)}`)
    }),
  ])
}
async function refresh(role = actor.value) {
  if (busy.value) return
  if (actor.value !== role) {
    actor.value = role
    state.value = publications.value = undefined
    filter.value = ''
    tab.value = role === 'reader' ? 1 : 0
  }
  busy.value = true
  errors.value = []
  notice.value = ''
  try { await load() } finally { busy.value = false }
}
onMounted(() => refresh())

const sample = 'service,status\napi,ok\nworker,timeout\napi,ok'
const csv = ref(sample)
const modal = ref<HTMLDialogElement>()
let attempt: { csv: string; requestId: string } | undefined
async function submit(path: string, payload: object, success: string) {
  if (busy.value) return
  busy.value = true
  errors.value = []
  notice.value = ''
  try {
    await request(actor.value, path, payload)
    if (path === 'tasks') {
      attempt = undefined
      csv.value = sample
      filter.value = ''
      tab.value = 0
    }
    notice.value = success
  } catch (err) {
    errors.value.push(message(err))
  } finally {
    modal.value?.close()
    await load()
    busy.value = false
  }
}
function create() {
  if (!csv.value.trim() || actor.value !== 'author' || busy.value) return
  if (attempt?.csv !== csv.value) {
    const requestId = crypto.randomUUID?.() ?? Array.from(crypto.getRandomValues(new Uint8Array(16)), n => n.toString(16).padStart(2, '0')).join('')
    attempt = { csv: csv.value, requestId }
  }
  submit('tasks', attempt, '任务已提交')
}
function act(task: Task, action: Action) {
  if (!allowed(actor.value, task.status).includes(action)) return
  if (['cancel', 'reject'].includes(action) && !confirm(`确认${actions[action]}？\n${task.id}`)) return
  submit(`tasks/${encodeURIComponent(task.id)}/${action}`, {version: task.version}, `${actions[action]}操作成功`)
}
function selectStage(stage: Status) {
  filter.value = tab.value === 0 && filter.value === stage ? '' : stage
  tab.value = 0
}
</script>

<template>
  <header><div class="wrap row">
    <div class="brand"><Orbit /> Thread Zero <span>hoje</span></div>
    <div class="switcher">
      <small>演示角色 · 非真实认证</small>
      <div class="roles"><button v-for="(name, key) in roles" :key="key" :aria-pressed="actor === key" :disabled="busy" @click="refresh(key)">{{ name }}</button></div>
    </div>
  </div></header>
  <main class="wrap" :aria-busy="busy">
    <section class="hero row">
      <div><small>THREAD ZERO &nbsp; / &nbsp; CONSOLE</small><h1>任务管理台</h1></div>
      <div class="tools">
        <button :disabled="busy" @click="refresh()"><RefreshCw :class="{spin: busy}"/>刷新</button>
        <template v-if="actor === 'author'">
          <button :disabled="busy || !state" @click="submit('dispatch', {}, '发件箱已执行')"><Send/>执行发件箱</button>
          <button class="primary" :disabled="busy || !state" @click="modal?.showModal()"><Plus/>新建任务</button>
        </template>
      </div>
    </section>
    <div v-if="notice" role="status">{{ notice }}</div>
    <div v-for="error in errors" :key="error" role="alert">{{ error }}</div>
    <section class="stages" aria-label="按流程状态筛选">
      <button v-for="(stage, i) in stages" :key="stage" :class="stage" :aria-pressed="tab === 0 && filter === stage" @click="selectStage(stage)">
        <span><i/>{{ labels[stage] }}<small>0{{ i + 1 }}</small></span>
        <strong>{{ count(stage) ?? '—' }}</strong><ChevronRight/>
      </button>
    </section>
    <div class="layout">
      <section class="panel">
        <nav><button v-for="(item, i) in tabs" :key="item.name" :aria-pressed="tab === i" @click="tab = i"><component :is="item.icon"/>{{ item.name }}</button></nav>
        <template v-if="tab === 0">
          <div class="row filters"><small>共 {{ state ? tasks.length : '—' }} 项任务</small>
            <select v-model="filter" aria-label="筛选任务状态"><option value="">全部状态</option><option v-for="(name, key) in labels" :key="key" :value="key">{{ name }}</option></select>
          </div>
          <article v-for="task in tasks" :key="task.id">
            <div class="row"><b>{{ task.id }}</b><span class="badge" :class="task.status"><i/>{{ labels[task.status] }}</span></div>
            <small><Layers/> {{ task.workspace }} · 版本 {{ task.version }}</small>
            <details><summary>任务详情</summary>
              <small>操作 ID</small><pre>{{ task.operationId || '—' }}</pre>
              <small>分析报告</small><pre>{{ display(task.report) }}</pre>
              <small>复核结果</small><pre>{{ display(task.review) }}</pre>
            </details>
            <div v-if="allowed(actor, task.status).length" class="tools">
              <button v-for="action in allowed(actor, task.status)" :key="action" :disabled="busy" :class="['approve','review'].includes(action) ? 'primary' : 'danger'" @click="act(task, action)">{{ actions[action] }}</button>
            </div>
          </article>
          <div v-if="!tasks.length" class="empty"><Inbox/>{{ !state ? busy ? '正在读取任务…' : '任务暂不可用' : filter ? '没有符合筛选条件的任务' : '暂无任务' }}
            <button v-if="filter" @click="filter = ''">清除筛选</button>
            <small v-else-if="state && actor === 'author'">点击「新建任务」可使用样例 CSV 开始。</small>
          </div>
        </template>
        <template v-else-if="tab === 1">
          <article v-for="item in publications" :key="item.taskId"><b>{{ item.taskId }}</b><pre>{{ display(item.report) }}</pre></article>
          <div v-if="!publications?.length" class="empty"><BookOpen/>{{ publications ? '暂无发布报告' : busy ? '正在读取报告…' : '报告暂不可用' }}</div>
        </template>
        <template v-else>
          <article v-for="(event, index) in state?.events" :key="index">
            <div class="row"><b>{{ event.kind }}</b><small>{{ time(event.at) }}</small></div>
            <small>{{ event.taskId }}</small><pre>{{ display(event.detail) }}</pre>
          </article>
          <div v-if="!state?.events.length" class="empty"><Activity/>{{ state ? '暂无事件' : busy ? '正在读取事件…' : '事件暂不可用' }}</div>
        </template>
      </section>
      <aside>
        <section class="panel"><h2><Cpu/>智能体状态</h2>
          <article v-for="agent in state?.agents" :key="agent.id">
            <div class="row"><b>{{ agent.id }}</b><span class="badge" :class="{PUBLISHED: agent.ready}"><i/>{{ agent.ready ? '就绪' : '未就绪' }}</span></div>
            <small>{{ agent.workspace }} · {{ agent.capability }}</small>
            <small>纪元 {{ agent.epoch }} · {{ agent.expiresAt?.startsWith('+1000000000') ? '本地常驻' : '到期 ' + time(agent.expiresAt) }}</small>
          </article>
          <div v-if="!state?.agents.length" class="empty">{{ state ? '暂无智能体' : busy ? '正在读取…' : '状态暂不可用' }}</div>
        </section>
        <section class="guide"><h2><Orbit/>协作流程</h2>
          <p>作者提交 CSV 后，切换到复核员完成复核。再由作者审批，并执行发件箱发布已批准的报告。</p>
          <p>切换到读者可查看发布报告。</p>
        </section>
      </aside>
    </div>
  </main>
  <dialog ref="modal" aria-labelledby="create-title" @cancel="busy && $event.preventDefault()">
    <form @submit.prevent="create">
      <div class="row"><h2 id="create-title">新建任务</h2><button type="button" aria-label="关闭" :disabled="busy" @click="modal?.close()"><X/></button></div>
      <label for="csv">CSV 数据</label>
      <textarea id="csv" v-model="csv" rows="7" :disabled="busy" spellcheck="false" required></textarea>
      <div class="row"><button type="button" :disabled="busy" @click="csv = sample">恢复样例</button><button class="primary" :disabled="busy || !csv.trim()">{{ busy ? '提交中…' : '提交任务' }}</button></div>
    </form>
  </dialog>
</template>
