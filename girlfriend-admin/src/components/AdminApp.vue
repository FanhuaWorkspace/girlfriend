<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue';

const API = '/gf/api/v1';
const token = ref(localStorage.getItem('gf_token') || '');
const username = ref(localStorage.getItem('gf_user') || '');
const view = ref((location.hash || '#/overview').replace('#/', ''));
const loading = ref(false);
const error = ref('');
const okMsg = ref('');

const loginForm = reactive({ username: 'admin', password: '' });

const health = ref(null);
const gateway = ref(null);
const persona = ref(null);
const conversations = ref([]);
const activeConversation = ref('');
const messages = ref([]);
const memories = ref([]);
const candidates = ref([]);
const providers = ref([]);
const tasks = ref([]);
const taskLogs = ref({});
const globalPaused = ref(false);
const audit = ref([]);

const newTask = reactive({ type: 'DAILY', cronExpr: '0 0 9 * * *', runAt: '', messageTemplate: '' });

const navItems = [
  ['overview', '概览'],
  ['persona', '人格'],
  ['conversations', '对话'],
  ['memories', '记忆'],
  ['models', '模型'],
  ['tasks', '主动任务'],
  ['audit', '审计'],
];

async function api(path, options = {}) {
  const headers = { 'Content-Type': 'application/json', ...(options.headers || {}) };
  if (token.value) headers.Authorization = `Bearer ${token.value}`;
  const res = await fetch(API + path, { ...options, headers });
  if (res.status === 401) {
    logout();
    throw new Error('登录已失效，请重新登录');
  }
  const body = await res.json().catch(() => ({}));
  if (!res.ok || (body.code && body.code !== 'OK')) {
    throw new Error(body.message || `请求失败 (${res.status})`);
  }
  return body.data;
}

function flash(msg) {
  okMsg.value = msg;
  setTimeout(() => (okMsg.value = ''), 2500);
}

async function login() {
  error.value = '';
  try {
    const data = await api('/auth/login', {
      method: 'POST',
      body: JSON.stringify({ username: loginForm.username, password: loginForm.password }),
    });
    token.value = data.accessToken;
    username.value = data.username;
    localStorage.setItem('gf_token', token.value);
    localStorage.setItem('gf_user', username.value);
    await loadView();
  } catch (e) {
    error.value = e.message;
  }
}

function logout() {
  token.value = '';
  username.value = '';
  localStorage.removeItem('gf_token');
  localStorage.removeItem('gf_user');
}

async function loadView() {
  if (!token.value) return;
  loading.value = true;
  error.value = '';
  try {
    if (view.value === 'overview') {
      health.value = await api('/system/health');
      gateway.value = await api('/gateway/status');
    } else if (view.value === 'persona') {
      persona.value = await api('/personas/active');
    } else if (view.value === 'conversations') {
      conversations.value = await api('/conversations');
      if (!activeConversation.value && conversations.value.length) {
        activeConversation.value = conversations.value[0].publicId;
      }
      if (activeConversation.value) await loadMessages(activeConversation.value);
    } else if (view.value === 'memories') {
      memories.value = await api('/memories?status=ACTIVE');
      candidates.value = await api('/memories/candidates');
    } else if (view.value === 'models') {
      providers.value = await api('/llm/providers');
    } else if (view.value === 'tasks') {
      tasks.value = await api('/tasks');
      globalPaused.value = await api('/tasks/global-paused');
    } else if (view.value === 'audit') {
      audit.value = await api('/audit');
    }
  } catch (e) {
    error.value = e.message;
  } finally {
    loading.value = false;
  }
}

async function loadMessages(publicId) {
  activeConversation.value = publicId;
  messages.value = await api(`/conversations/${publicId}/messages?limit=80`);
}

async function savePersona() {
  try {
    persona.value = await api(`/personas/${persona.value.publicId}`, {
      method: 'PUT',
      body: JSON.stringify(persona.value.config),
    });
    flash('人格已保存（版本 +1）');
  } catch (e) {
    error.value = e.message;
  }
}

async function approveCandidate(id) {
  try {
    await api(`/memories/candidates/${id}/approve`, { method: 'POST', body: '{}' });
    flash('已通过');
    await loadView();
  } catch (e) {
    error.value = e.message;
  }
}

async function rejectCandidate(id) {
  try {
    await api(`/memories/candidates/${id}/reject`, { method: 'POST' });
    flash('已拒绝');
    await loadView();
  } catch (e) {
    error.value = e.message;
  }
}

async function deleteMemory(id) {
  if (!confirm('删除后不会再被检索，确认？')) return;
  try {
    await api(`/memories/${id}`, { method: 'DELETE' });
    flash('已删除');
    await loadView();
  } catch (e) {
    error.value = e.message;
  }
}

async function createTask() {
  try {
    const payload = {
      type: newTask.type,
      messageTemplate: newTask.messageTemplate,
      timezone: 'Asia/Shanghai',
    };
    if (newTask.type === 'ONCE') payload.runAt = new Date(newTask.runAt).toISOString();
    else payload.cronExpr = newTask.cronExpr;
    await api('/tasks', { method: 'POST', body: JSON.stringify(payload) });
    newTask.messageTemplate = '';
    flash('任务已创建');
    await loadView();
  } catch (e) {
    error.value = e.message;
  }
}

async function taskAction(task, action) {
  try {
    if (action === 'delete') {
      if (!confirm('删除任务？')) return;
      await api(`/tasks/${task.publicId}`, { method: 'DELETE' });
    } else {
      await api(`/tasks/${task.publicId}/${action}`, { method: 'POST' });
    }
    await loadView();
  } catch (e) {
    error.value = e.message;
  }
}

async function loadTaskLogs(task) {
  try {
    taskLogs.value[task.publicId] = await api(`/tasks/${task.publicId}/logs`);
  } catch (e) {
    error.value = e.message;
  }
}

async function toggleGlobalPause() {
  try {
    await api(`/tasks/${globalPaused.value ? 'global-resume' : 'global-pause'}`, { method: 'POST' });
    globalPaused.value = await api('/tasks/global-paused');
    flash(globalPaused.value ? '已全局暂停' : '已恢复发送');
  } catch (e) {
    error.value = e.message;
  }
}

function taskStatus(t) {
  if (!t.enabled) return '已结束';
  if (t.paused) return '已暂停';
  return '运行中';
}

async function saveProvider(p) {
  try {
    await api(`/llm/providers/${p.publicId}`, {
      method: 'PUT',
      body: JSON.stringify({ baseUrl: p.baseUrl, model: p.model, enabled: p.enabled }),
    });
    flash('模型配置已保存');
    await loadView();
  } catch (e) {
    error.value = e.message;
  }
}

const healthy = computed(() => health.value?.status === 'UP');

onMounted(() => {
  if (token.value) loadView();
});

watch(view, (v) => {
  location.hash = '#/' + v;
  loadView();
});
</script>

<template>
  <div class="shell">
    <aside v-if="token" class="side">
      <div class="brand">Project Girlfriend</div>
      <nav>
        <button
          v-for="[key, label] in navItems"
          :key="key"
          :class="{ active: view === key }"
          @click="view = key"
        >
          {{ label }}
        </button>
      </nav>
      <div class="who">
        <div>{{ username }}</div>
        <button class="ghost" @click="logout()">退出</button>
      </div>
    </aside>

    <main class="main">
      <div v-if="error" class="banner err">{{ error }}</div>
      <div v-if="okMsg" class="banner ok">{{ okMsg }}</div>

      <section v-if="!token" class="login">
        <h1>管理后台</h1>
        <p class="hint">Project Girlfriend · 仅限所有者</p>
        <label>用户名<input v-model="loginForm.username" autocomplete="username" /></label>
        <label>密码<input v-model="loginForm.password" type="password" autocomplete="current-password" @keyup.enter="login" /></label>
        <button class="primary" @click="login">登录</button>
      </section>

      <section v-else-if="loading" class="loading">加载中…</section>

      <template v-else>
        <section v-if="view === 'overview'">
          <h2>概览</h2>
          <div class="cards">
            <div class="card">
              <div class="k">系统</div>
              <div class="v" :class="healthy ? 'up' : 'down'">{{ health?.status || '—' }}</div>
              <div class="sub">{{ health?.version }}</div>
            </div>
            <div class="card">
              <div class="k">数据库</div>
              <div class="v">{{ health?.components?.database || '—' }}</div>
            </div>
            <div class="card">
              <div class="k">LLM</div>
              <div class="v">{{ health?.components?.llm || '—' }}</div>
            </div>
            <div class="card">
              <div class="k">网关</div>
              <div class="v">{{ gateway?.type }} / {{ gateway?.connected ? '已连接' : '未连接' }}</div>
              <div class="sub">{{ gateway?.selfId }}</div>
            </div>
          </div>
          <p class="hint">运行 {{ health?.uptimeSeconds }} 秒 · {{ health?.timestamp }}</p>
        </section>

        <section v-else-if="view === 'persona' && persona">
          <h2>人格 <span class="tag">v{{ persona.version }}</span></h2>
          <div class="grid">
            <label>姓名<input v-model="persona.config.name" /></label>
            <label>回复长度
              <select v-model="persona.config.replyLength">
                <option value="SHORT">短</option><option value="MEDIUM">中</option><option value="LONG">长</option>
              </select>
            </label>
            <label>表情使用
              <select v-model="persona.config.emojiLevel">
                <option value="NONE">无</option><option value="LOW">少</option><option value="MEDIUM">中</option><option value="HIGH">多</option>
              </select>
            </label>
            <label>主动性
              <select v-model="persona.config.proactiveness">
                <option value="PASSIVE">被动</option><option value="NORMAL">正常</option><option value="ACTIVE">主动</option>
              </select>
            </label>
          </div>
          <label>背景<textarea v-model="persona.config.background" rows="4" /></label>
          <label>语言风格<textarea v-model="persona.config.languageStyle" rows="3" /></label>
          <label>性格（逗号分隔）<input :value="persona.config.traits.join(',')" @input="persona.config.traits = $event.target.value.split(',').map(s => s.trim()).filter(Boolean)" /></label>
          <label>边界（逗号分隔）<input :value="persona.config.boundaries.join(',')" @input="persona.config.boundaries = $event.target.value.split(',').map(s => s.trim()).filter(Boolean)" /></label>
          <button class="primary" @click="savePersona">保存</button>
        </section>

        <section v-else-if="view === 'conversations'">
          <h2>对话</h2>
          <div class="split">
            <ul class="list">
              <li v-for="c in conversations" :key="c.publicId" :class="{ active: c.publicId === activeConversation }" @click="loadMessages(c.publicId)">
                <div>{{ c.publicId.slice(0, 8) }}…</div>
                <div class="sub">{{ c.messageCount }} 条 · {{ c.lastMessageAt }}</div>
              </li>
            </ul>
            <div class="messages">
              <div v-for="(m, i) in messages" :key="i" class="msg" :class="m.role.toLowerCase()">
                <div class="role">{{ m.role }}</div>
                <div class="text">{{ m.content }}</div>
                <div class="sub">{{ m.occurredAt }} · {{ m.sendStatus }}</div>
              </div>
            </div>
          </div>
        </section>

        <section v-else-if="view === 'memories'">
          <h2>记忆</h2>
          <h3>待审核候选 ({{ candidates.length }})</h3>
          <div v-for="c in candidates" :key="c.publicId" class="row">
            <span class="tag">{{ c.type }}</span>
            <span class="grow">{{ c.content }}</span>
            <button class="mini" @click="approveCandidate(c.publicId)">通过</button>
            <button class="mini ghost" @click="rejectCandidate(c.publicId)">拒绝</button>
          </div>
          <h3>已生效 ({{ memories.length }})</h3>
          <div v-for="m in memories" :key="m.publicId" class="row">
            <span class="tag">{{ m.type }}</span>
            <span class="grow">{{ m.content }}</span>
            <button class="mini ghost" @click="deleteMemory(m.publicId)">删除</button>
          </div>
        </section>

        <section v-else-if="view === 'models'">
          <h2>模型</h2>
          <p class="hint">Key 只以掩码展示；修改 Base URL / 模型名后点保存立即生效。</p>
          <div v-for="p in providers" :key="p.publicId" class="card wide">
            <div class="row">
              <strong>{{ p.name }}</strong>
              <span class="tag">{{ p.enabled ? '启用' : '停用' }}</span>
              <span class="sub">Key：{{ p.apiKeyMasked }}</span>
            </div>
            <label>Base URL<input v-model="p.baseUrl" /></label>
            <label>模型名<input v-model="p.model" /></label>
            <div class="row">
              <label class="inline"><input type="checkbox" v-model="p.enabled" /> 启用</label>
              <button class="primary" @click="saveProvider(p)">保存</button>
            </div>
            <div class="sub">超时 {{ p.timeoutMs }}ms · 重试 {{ p.maxRetries }}</div>
          </div>
        </section>

        <section v-else-if="view === 'tasks'">
          <h2>主动任务</h2>
          <div class="row">
            <span class="tag" :class="globalPaused ? 'warn' : ''">{{ globalPaused ? '全局已暂停' : '全局运行中' }}</span>
            <button class="mini" @click="toggleGlobalPause">{{ globalPaused ? '恢复全局' : '全局暂停' }}</button>
            <span class="sub">每日上限默认 3 条，静默时段 23:00–08:00</span>
          </div>
          <div class="row">
            <select v-model="newTask.type">
              <option value="DAILY">每天</option><option value="WEEKLY">每周</option><option value="ONCE">一次性</option>
            </select>
            <input v-if="newTask.type !== 'ONCE'" v-model="newTask.cronExpr" placeholder="cron: 0 0 9 * * *" />
            <input v-else v-model="newTask.runAt" type="datetime-local" />
            <input v-model="newTask.messageTemplate" class="grow" placeholder="消息内容（≤500 字）" />
            <button class="primary" @click="createTask">创建</button>
          </div>
          <div v-for="t in tasks" :key="t.publicId" class="card wide">
            <div class="row">
              <span class="tag">{{ t.type }}</span>
              <span class="tag" :class="taskStatus(t) === '运行中' ? '' : 'warn'">{{ taskStatus(t) }}</span>
              <span class="grow">{{ t.messageTemplate }}</span>
            </div>
            <div class="sub">下次：{{ t.nextRunAt || '—' }} · 上次：{{ t.lastRunAt || '—' }}</div>
            <div class="row">
              <button v-if="t.enabled" class="mini ghost" @click="taskAction(t, t.paused ? 'resume' : 'pause')">
                {{ t.paused ? '恢复' : '暂停' }}
              </button>
              <button class="mini ghost" @click="loadTaskLogs(t)">日志</button>
              <button class="mini ghost" @click="taskAction(t, 'delete')">删除</button>
            </div>
            <div v-if="taskLogs[t.publicId]" class="logs">
              <div v-for="(l, i) in taskLogs[t.publicId]" :key="i">{{ l.createdAt }} · {{ l.status }} {{ l.reason || '' }}</div>
            </div>
          </div>
        </section>

        <section v-else-if="view === 'audit'">
          <h2>审计日志</h2>
          <table>
            <thead><tr><th>时间</th><th>动作</th><th>对象</th><th>结果</th><th>详情</th></tr></thead>
            <tbody>
              <tr v-for="(a, i) in audit" :key="i">
                <td>{{ a.createdAt }}</td><td>{{ a.action }}</td>
                <td>{{ a.targetType }} / {{ a.targetId }}</td><td>{{ a.result }}</td>
                <td class="sub">{{ a.detail }}</td>
              </tr>
            </tbody>
          </table>
        </section>
      </template>
    </main>
  </div>
</template>

<style>
:root { color-scheme: light; }
* { box-sizing: border-box; }
body { margin: 0; font-family: system-ui, -apple-system, 'Segoe UI', 'PingFang SC', 'Microsoft YaHei', sans-serif; background: #f6f7f9; color: #1f2328; }
.shell { display: flex; min-height: 100vh; }
.side { width: 200px; background: #1b1f27; color: #cfd6e4; padding: 16px; display: flex; flex-direction: column; gap: 16px; }
.brand { font-weight: 700; color: #fff; }
.side nav { display: flex; flex-direction: column; gap: 4px; }
.side nav button { background: transparent; border: 0; color: #cfd6e4; text-align: left; padding: 8px 10px; border-radius: 6px; cursor: pointer; }
.side nav button.active, .side nav button:hover { background: #2c333f; color: #fff; }
.who { margin-top: auto; display: flex; justify-content: space-between; align-items: center; font-size: 12px; }
.main { flex: 1; padding: 24px 28px; max-width: 1200px; }
h2 { margin: 0 0 16px; font-size: 20px; }
h3 { margin: 20px 0 8px; font-size: 14px; color: #57606a; }
label { display: block; margin-bottom: 12px; font-size: 13px; color: #57606a; }
input, textarea, select { width: 100%; padding: 8px 10px; border: 1px solid #d0d7de; border-radius: 6px; font: inherit; background: #fff; margin-top: 4px; }
button { font: inherit; cursor: pointer; border-radius: 6px; border: 1px solid #d0d7de; background: #fff; padding: 6px 12px; }
button.primary { background: #e05a7a; border-color: #e05a7a; color: #fff; }
button.ghost { background: transparent; }
button.mini { padding: 3px 8px; font-size: 12px; }
.cards { display: grid; grid-template-columns: repeat(auto-fit, minmax(180px, 1fr)); gap: 12px; }
.card { background: #fff; border: 1px solid #e5e7eb; border-radius: 10px; padding: 14px; }
.card.wide { margin-bottom: 12px; }
.k { font-size: 12px; color: #6b7280; }
.v { font-size: 18px; font-weight: 600; margin-top: 4px; }
.v.up { color: #16803c; } .v.down { color: #cf222e; }
.sub { font-size: 12px; color: #6b7280; }
.hint { color: #6b7280; font-size: 13px; }
.tag { display: inline-block; background: #eef2ff; color: #4338ca; border-radius: 4px; padding: 1px 6px; font-size: 12px; margin-right: 6px; }
.tag.warn { background: #fff7ed; color: #b45309; }
label.inline { display: inline-flex; align-items: center; gap: 6px; margin: 0; }
label.inline input { width: auto; margin: 0; }
.row { display: flex; gap: 8px; align-items: center; margin-bottom: 8px; flex-wrap: wrap; }
.row > input:not(.grow), .row > select { width: auto; min-width: 140px; flex: 0 0 auto; margin-top: 0; }
.row > input.grow { width: auto; flex: 1 1 220px; margin-top: 0; }
.row > button { flex: 0 0 auto; }
.grow { flex: 1; }
.banner { padding: 8px 12px; border-radius: 6px; margin-bottom: 12px; font-size: 13px; }
.banner.err { background: #fff1f0; color: #cf222e; border: 1px solid #ffcecb; }
.banner.ok { background: #edfdf3; color: #16803c; border: 1px solid #c6f0d5; }
.login { max-width: 320px; margin: 12vh auto; background: #fff; padding: 28px; border-radius: 12px; border: 1px solid #e5e7eb; }
.split { display: grid; grid-template-columns: 260px 1fr; gap: 16px; }
.list { list-style: none; margin: 0; padding: 0; }
.list li { padding: 10px; border: 1px solid #e5e7eb; border-radius: 8px; margin-bottom: 8px; cursor: pointer; background: #fff; }
.list li.active { border-color: #e05a7a; }
.messages { max-height: 70vh; overflow: auto; }
.msg { background: #fff; border: 1px solid #e5e7eb; border-radius: 8px; padding: 10px; margin-bottom: 8px; }
.msg.user { border-left: 3px solid #4338ca; }
.msg.assistant { border-left: 3px solid #e05a7a; }
.msg .role { font-size: 11px; color: #6b7280; }
.msg .text { white-space: pre-wrap; margin: 4px 0; }
.logs { margin-top: 8px; font-size: 12px; color: #6b7280; }
table { width: 100%; border-collapse: collapse; background: #fff; font-size: 13px; }
th, td { text-align: left; padding: 8px; border-bottom: 1px solid #eef0f3; vertical-align: top; }
</style>
