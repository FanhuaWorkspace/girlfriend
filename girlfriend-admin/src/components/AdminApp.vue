<script setup>
import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue';

const API = '/gf/api/v1';
function wallpaperUrl() {
  // 按当前页面地址解析，避免部署路径变化导致 404
  const base = typeof window !== 'undefined' ? new URL('./', window.location.href).href : '/gf/admin/';
  return `url("${base}wallpaper.jpg?v=20261122")`;
}
const token = ref(localStorage.getItem('gf_token') || '');
const username = ref(localStorage.getItem('gf_user') || '');
const view = ref((location.hash || '#/overview').replace('#/', ''));
const loading = ref(false);
const error = ref('');
const okMsg = ref('');
const lastUpdated = ref('');

const loginForm = reactive({ username: 'admin', password: '' });

const health = ref(null);
const gateway = ref(null);
const persona = ref(null);
const defFormat = ref('MARKDOWN');
const defContent = ref('');
const defNote = ref('');
const defVersions = ref([]);
const defCurrent = ref(null);
const defHint = ref('');
const defPreview = ref('');
const schemaInfo = ref(null);
const allPersonas = ref([]);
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
const usage = ref(null);
const memStats = ref(null);
const memRecords = ref([]);
const memFilter = ref('pending_review');
const memTimeline = ref(null);
const memError = ref('');
const memLoading = ref(false);
const deadEvents = ref([]);
const configs = ref(null);
const limitDraft = ref('');
const quietStart = ref('23:00');
const quietEnd = ref('08:00');

const newTask = reactive({
  type: 'DAILY',
  time: '09:00',
  weekday: 'MON',
  runAt: '',
  messageTemplate: '',
  generationMode: 'TEMPLATE',
  aiPrompt: '',
});
const newProvider = reactive({ name: '', baseUrl: 'https://api.deepseek.com', model: 'deepseek-flash', apiKey: '' });
const passwordForm = reactive({ currentPassword: '', newPassword: '' });

const navItems = [
  ['overview', '概览'],
  ['persona', '人格'],
  ['conversations', '对话'],
  ['memories', '记忆'],
  ['models', '模型'],
  ['tasks', '主动任务'],
  ['audit', '审计'],
  ['account', '账号'],
];

const titles = Object.fromEntries(navItems);

const icons = {
  overview: 'M3 3h7v7H3zM14 3h7v7h-7zM14 14h7v7h-7zM3 14h7v7H3z',
  persona: 'M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2M12 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8z',
  conversations: 'M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z',
  memories: 'M12 2 2 7l10 5 10-5-10-5zM2 17l10 5 10-5M2 12l10 5 10-5',
  models: 'M4 4h16v16H4zM9 9h6v6H9z',
  tasks: 'M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20zM12 6v6l4 2',
  audit: 'M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8zM14 2v6h6M16 13H8M16 17H8',
  account: 'M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 1 1-4 0v-.09a1.65 1.65 0 0 0-1-1.51 1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 1 1 0-4h.09a1.65 1.65 0 0 0 1.51-1 1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06a1.65 1.65 0 0 0 1.82.33h.09a1.65 1.65 0 0 0 1-1.51V3a2 2 0 1 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82v.09a1.65 1.65 0 0 0 1.51 1H21a2 2 0 1 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z',
};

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

async function refresh() {
  await loadView();
  flash('已刷新');
}

async function loadView() {
  if (!token.value) return;
  loading.value = true;
  error.value = '';
  try {
    if (view.value === 'overview') {
      health.value = await api('/system/health');
      gateway.value = await api('/gateway/status');
      usage.value = await api('/llm/usage?days=7').catch(() => null);
    } else if (view.value === 'persona') {
      persona.value = await api('/personas/active');
      await loadDefinitions();
    } else if (view.value === 'conversations') {
      conversations.value = await api('/conversations');
      if (!activeConversation.value && conversations.value.length) {
        activeConversation.value = conversations.value[0].publicId;
      }
      if (activeConversation.value) await loadMessages(activeConversation.value);
    } else if (view.value === 'memories') {
      await loadMemoryAdmin();
    } else if (view.value === 'models') {
      providers.value = await api('/llm/providers');
    } else if (view.value === 'tasks') {
      tasks.value = await api('/tasks');
      globalPaused.value = await api('/tasks/global-paused');
      configs.value = await api('/system/config');
      limitDraft.value = configs.value?.['proactive.daily_limit'] ?? '';
      quietStart.value = configs.value?.['proactive.quiet_start'] ?? '23:00';
      quietEnd.value = configs.value?.['proactive.quiet_end'] ?? '08:00';
    } else if (view.value === 'audit') {
      audit.value = await api('/audit');
    }
    lastUpdated.value = new Date().toLocaleTimeString();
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

async function loadDefinitions() {
  if (!persona.value) return;
  try {
    allPersonas.value = await api('/personas').catch(() => []);
    defVersions.value = await api(`/personas/${persona.value.publicId}/definitions`);
    if (!schemaInfo.value) {
      schemaInfo.value = await api('/character-framework/schema').catch(() => null);
    }
    defCurrent.value = await api(`/personas/${persona.value.publicId}/definitions/current`).catch(() => null);
  } catch (e) {
    defVersions.value = [];
    defCurrent.value = null;
  }
}

async function importDefinition() {
  if (!defContent.value.trim()) {
    error.value = '请先粘贴角色定义内容';
    return;
  }
  try {
    const res = await api(`/personas/${persona.value.publicId}/definitions/import`, {
      method: 'POST',
      body: JSON.stringify({ format: defFormat.value, content: defContent.value, note: defNote.value || null }),
    });
    if (res.duplicate) {
      flash('内容与已有版本完全相同，未创建新版本');
    } else {
      flash(`已导入 v${res.version.versionNumber}（待激活）`);
      defContent.value = '';
      defNote.value = '';
    }
    await loadDefinitions();
  } catch (e) {
    error.value = e.message;
  }
}

async function validateDefinition() {
  if (!defContent.value.trim()) {
    error.value = '请先粘贴角色定义内容';
    return;
  }
  try {
    const res = await api(`/personas/${persona.value.publicId}/definitions/validate`, {
      method: 'POST',
      body: JSON.stringify({ format: defFormat.value, content: defContent.value }),
    });
    defHint.value = `解析出 ${res.sectionCount} 个章节，其中未识别 ${res.unknownSectionCount} 个（会按 custom 保留）`;
  } catch (e) {
    error.value = e.message;
  }
}

async function switchPersona(publicId) {
  if (!confirm('切换后全局活动角色会变更，当前角色将被停用。继续？')) return;
  try {
    await api(`/personas/${publicId}/activate`, { method: 'POST', body: '{}' });
    persona.value = await api('/personas/active');
    await loadDefinitions();
    flash('已切换活动角色');
  } catch (e) {
    error.value = e.message;
  }
}

function labelOf(key) {
  const section = schemaInfo.value?.sections?.find((s) => s.key === key || (key || '').startsWith('custom:'));
  if (!section) return key;
  return section.label || section.key;
}

async function previewDefinition() {
  try {
    const res = await api(`/personas/${persona.value.publicId}/definitions/prompt-preview`);
    defPreview.value = res.injected ? res.block : '（当前定义只有核心章节，没有额外内容注入）';
  } catch (e) {
    error.value = e.message;
  }
}

async function activateDefinition(versionPublicId) {
  if (!confirm('激活这个版本？会立即替换角色当前配置。')) return;
  try {
    await api(`/personas/${persona.value.publicId}/definitions/${versionPublicId}/activate`, { method: 'POST', body: '{}' });
    flash('已激活');
    persona.value = await api('/personas/active');
    await loadDefinitions();
  } catch (e) {
    error.value = e.message;
  }
}

async function loadMemoryAdmin(retry = 1) {
  memLoading.value = true;
  try {
    memStats.value = await api('/memory/stats');
    const list = await api(`/memory/records?status=${memFilter.value}&limit=100`);
    memRecords.value = list?.items || [];
    deadEvents.value = (await api('/memory/outbox/dead?limit=20').catch(() => null))?.items || [];
    memError.value = '';
  } catch (e) {
    // 首次打开偶发超时：自动重试一次，仍失败就把错误显式显示出来
    if (retry > 0) {
      await new Promise((r) => setTimeout(r, 500));
      return loadMemoryAdmin(retry - 1);
    }
    memError.value = e.message || '记忆服务暂时不可用';
    memRecords.value = [];
  } finally {
    memLoading.value = false;
  }
}

async function setMemFilter(status) {
  memFilter.value = status;
  await loadMemoryAdmin(1);
}

async function openTimeline(publicId) {
  try {
    memTimeline.value = await api(`/memory/records/${publicId}/timeline`);
  } catch (e) {
    error.value = e.message;
  }
}

async function reviewMemory(publicId, action) {
  try {
    await api(`/memory/records/${publicId}/${action}`, {
      method: 'POST',
      body: JSON.stringify({ reason: action === 'approve' ? 'admin approved' : 'admin rejected' }),
    });
    flash(action === 'approve' ? '已通过' : '已拒绝');
    await loadMemoryAdmin();
  } catch (e) {
    error.value = e.message;
  }
}

async function retryDeadEvents() {
  try {
    await api('/memory/outbox/retry-dead', { method: 'POST', body: '{}' });
    flash('已重新入队');
    await loadMemoryAdmin();
  } catch (e) {
    error.value = e.message;
  }
}
async function editMemory(m) {
  const next = prompt('编辑记忆内容（保存后版本 +1，并重新进入待审核）：', m.content);
  if (next === null || !next.trim() || next === m.content) return;
  try {
    await api(`/memory/records/${m.public_id}`, {
      method: 'PUT',
      body: JSON.stringify({ content: next.trim(), expectedVersion: m.current_version, reason: 'admin edit' }),
    });
    flash('已保存，新版本进入待审核');
    await loadMemoryAdmin();
  } catch (e) {
    error.value = e.message;
  }
}
async function archiveConversation(publicId) {
  if (!confirm('归档这个会话？归档后它不再出现在列表里，模型也看不到它的内容。')) return;
  try {
    await api(`/conversations/${publicId}/archive`, { method: 'POST', body: '{}' });
    flash('已归档');
    if (activeConversation.value === publicId) {
      activeConversation.value = '';
      messages.value = [];
    }
    await loadView();
  } catch (e) {
    error.value = e.message;
  }
}
async function purgeAllMemories() {
  const typed = prompt('这会删除全部长期记忆且不可恢复。\n请输入「清空所有记忆」确认：');
  if (typed !== '清空所有记忆') {
    if (typed !== null) flash('已取消（确认文字不匹配）');
    return;
  }
  try {
    const res = await api('/memory/records/purge', {
      method: 'POST',
      body: JSON.stringify({ confirm: 'PURGE' }),
    });
    flash(`已清空 ${res.purged} 条记忆`);
    await loadMemoryAdmin();
  } catch (e) {
    error.value = e.message;
  }
}
async function resetContext() {
  if (!confirm('清空上下文？当前会话会归档，下一条消息开始新会话（聊天记录与长期记忆都会保留）。')) return;
  try {
    const res = await api('/conversations/reset', { method: 'POST', body: '{}' });
    flash(`已归档 ${res.archived} 个会话，下一条消息开始新上下文`);
    activeConversation.value = '';
    messages.value = [];
    await loadView();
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

/** 把「每天 09:00」「每周一 09:00」翻译成 cron，避免让用户直接写表达式。 */
function buildCron() {
  const [hh, mm] = (newTask.time || '09:00').split(':');
  const h = Number(hh);
  const m = Number(mm);
  if (newTask.type === 'WEEKLY') {
    return `0 ${m} ${h} * * ${newTask.weekday}`;
  }
  return `0 ${m} ${h} * * *`;
}

function defaultRunAt() {
  const d = new Date(Date.now() + 10 * 60 * 1000);
  const pad = (n) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

async function createTask() {
  try {
    if (!newTask.messageTemplate.trim()) {
      throw new Error('请填写消息内容');
    }
    const payload = {
      type: newTask.type,
      messageTemplate: newTask.messageTemplate,
      timezone: 'Asia/Shanghai',
      generationMode: newTask.generationMode,
      aiPrompt: newTask.aiPrompt || null,
    };
    if (newTask.type === 'ONCE') {
      payload.runAt = new Date(newTask.runAt || defaultRunAt()).toISOString();
    } else {
      payload.cronExpr = buildCron();
    }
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

function describeSchedule(t) {
  if (t.type === 'ONCE') return t.runAt ? `一次性 · ${new Date(t.runAt).toLocaleString()}` : '一次性';
  const parts = (t.cronExpr || '').split(' ');
  if (parts.length === 6) {
    const time = `${String(parts[2]).padStart(2, '0')}:${String(parts[1]).padStart(2, '0')}`;
    if (parts[5] !== '*') {
      const map = { MON: '周一', TUE: '周二', WED: '周三', THU: '周四', FRI: '周五', SAT: '周六', SUN: '周日' };
      return `每${map[parts[5]] || parts[5]} ${time}`;
    }
    return `每天 ${time}`;
  }
  return t.cronExpr || '';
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

async function changePassword() {
  try {
    if (!passwordForm.currentPassword) throw new Error('请输入当前密码');
    if (passwordForm.newPassword.length < 10) throw new Error('新密码至少 10 位');
    await api('/auth/password', { method: 'POST', body: JSON.stringify(passwordForm) });
    passwordForm.currentPassword = '';
    passwordForm.newPassword = '';
    flash('密码已修改，请用新密码重新登录');
    setTimeout(logout, 800);
  } catch (e) {
    error.value = e.message;
  }
}

async function saveQuietHours() {
  try {
    configs.value = await api('/system/config', {
      method: 'PUT',
      body: JSON.stringify({ key: 'proactive.quiet_start', value: quietStart.value }),
    });
    configs.value = await api('/system/config', {
      method: 'PUT',
      body: JSON.stringify({ key: 'proactive.quiet_end', value: quietEnd.value }),
    });
    flash(`静默时段已改为 ${quietStart.value}–${quietEnd.value}`);
  } catch (e) {
    error.value = e.message;
  }
}
async function saveLimit() {
  try {
    configs.value = await api('/system/config', {
      method: 'PUT',
      body: JSON.stringify({ key: 'proactive.daily_limit', value: String(limitDraft.value).trim() }),
    });
    flash('每日上限已更新为 ' + configs.value['proactive.daily_limit']);
  } catch (e) {
    error.value = e.message;
  }
}

async function createProvider() {  try {
    if (!newProvider.name || !newProvider.model || !newProvider.apiKey) {
      throw new Error('名称、模型名、API Key 都要填');
    }
    await api('/llm/providers', { method: 'POST', body: JSON.stringify(newProvider) });
    newProvider.name = '';
    newProvider.apiKey = '';
    flash('模型已添加');
    await loadView();
  } catch (e) {
    error.value = e.message;
  }
}

const healthy = computed(() => health.value?.status === 'UP');

/* ── 泡泡物理引擎（自写：浮力 + 水阻 + 圆碰撞 + 指针排斥） ── */
const canvasRef = ref(null);
let bubbleRaf = 0;
let bubbleCleanup = null;

function startBubbles() {
  const canvas = canvasRef.value;
  if (!canvas || typeof window === 'undefined') return;
  if (window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;

  const ctx = canvas.getContext('2d');
  const dpr = Math.min(window.devicePixelRatio || 1, 2);
  let w = 0;
  let h = 0;

  const pointer = { x: -1e4, y: -1e4, on: false };
  const bubbles = [];
  const COUNT = 24;

  const resize = () => {
    w = window.innerWidth;
    h = window.innerHeight;
    canvas.width = Math.floor(w * dpr);
    canvas.height = Math.floor(h * dpr);
    canvas.style.width = w + 'px';
    canvas.style.height = h + 'px';
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
  };
  resize();

  const spawn = (initial) => {
    const r = 3 + Math.random() * 10;
    return {
      r,
      m: r * r,
      x: Math.random() * w,
      y: initial ? Math.random() * h : h + r + Math.random() * 40,
      vx: (Math.random() - 0.5) * 18,
      vy: -(12 + Math.random() * 26),
    };
  };
  for (let i = 0; i < COUNT; i++) bubbles.push(spawn(true));

  const onMove = (e) => { pointer.x = e.clientX; pointer.y = e.clientY; pointer.on = true; };
  const onLeave = () => { pointer.on = false; };
  window.addEventListener('pointermove', onMove, { passive: true });
  window.addEventListener('pointerleave', onLeave);
  window.addEventListener('resize', resize);

  let last = performance.now();
  let paused = false;
  const onVis = () => { paused = document.hidden; last = performance.now(); };
  document.addEventListener('visibilitychange', onVis);

  const integrate = (dt) => {
    for (const b of bubbles) {
      // 浮力：体积越大上升越快
      b.vy -= (46 + 26000 / b.m) * dt;
      // 水阻
      b.vx *= 1 - 1.1 * dt;
      b.vy *= 1 - 1.1 * dt;
      // 横向湍流
      b.vx += (Math.random() - 0.5) * 26 * dt;
      // 指针排斥
      if (pointer.on) {
        const dx = b.x - pointer.x;
        const dy = b.y - pointer.y;
        const d2 = dx * dx + dy * dy;
        const R = 120;
        if (d2 < R * R && d2 > 1) {
          const d = Math.sqrt(d2);
          const f = ((1 - d / R) * 1400) / Math.max(b.m, 12);
          b.vx += (dx / d) * f * dt;
          b.vy += (dy / d) * f * dt;
        }
      }
      b.vx = Math.max(-140, Math.min(140, b.vx));
      b.vy = Math.max(-170, Math.min(60, b.vy));
      b.x += b.vx * dt;
      b.y += b.vy * dt;
      if (b.x < b.r) { b.x = b.r; b.vx = Math.abs(b.vx) * 0.6; }
      if (b.x > w - b.r) { b.x = w - b.r; b.vx = -Math.abs(b.vx) * 0.6; }
      if (b.y < -b.r * 2) Object.assign(b, spawn(false));
    }
  };

  const collide = () => {
    for (let i = 0; i < bubbles.length; i++) {
      for (let j = i + 1; j < bubbles.length; j++) {
        const a = bubbles[i];
        const c = bubbles[j];
        const dx = c.x - a.x;
        const dy = c.y - a.y;
        const d2 = dx * dx + dy * dy;
        const minD = a.r + c.r;
        if (d2 >= minD * minD || d2 === 0) continue;
        const d = Math.sqrt(d2);
        const nx = dx / d;
        const ny = dy / d;
        const overlap = minD - d;
        const total = a.m + c.m;
        a.x -= nx * overlap * (c.m / total);
        a.y -= ny * overlap * (c.m / total);
        c.x += nx * overlap * (a.m / total);
        c.y += ny * overlap * (a.m / total);
        const rvx = c.vx - a.vx;
        const rvy = c.vy - a.vy;
        const vn = rvx * nx + rvy * ny;
        if (vn > 0) continue;
        const imp = (-(1 + 0.72) * vn) / (1 / a.m + 1 / c.m);
        a.vx -= (imp / a.m) * nx;
        a.vy -= (imp / a.m) * ny;
        c.vx += (imp / c.m) * nx;
        c.vy += (imp / c.m) * ny;
      }
    }
  };

  const draw = () => {
    ctx.clearRect(0, 0, w, h);
    for (const b of bubbles) {
      const g = ctx.createRadialGradient(b.x - b.r * 0.35, b.y - b.r * 0.35, Math.max(b.r * 0.15, 0.6), b.x, b.y, b.r);
      g.addColorStop(0, 'rgba(255,255,255,0.55)');
      g.addColorStop(0.55, 'rgba(95,211,232,0.22)');
      g.addColorStop(1, 'rgba(74,141,255,0.05)');
      ctx.beginPath();
      ctx.arc(b.x, b.y, b.r, 0, Math.PI * 2);
      ctx.fillStyle = g;
      ctx.fill();
      ctx.strokeStyle = 'rgba(95,211,232,0.18)';
      ctx.lineWidth = 0.8;
      ctx.stroke();
    }
  };

  const frame = (now) => {
    bubbleRaf = requestAnimationFrame(frame);
    const dt = Math.min((now - last) / 1000, 0.05);
    last = now;
    if (paused || dt <= 0) return;
    integrate(dt);
    collide();
    draw();
  };
  bubbleRaf = requestAnimationFrame(frame);

  bubbleCleanup = () => {
    cancelAnimationFrame(bubbleRaf);
    window.removeEventListener('pointermove', onMove);
    window.removeEventListener('pointerleave', onLeave);
    window.removeEventListener('resize', resize);
    document.removeEventListener('visibilitychange', onVis);
  };
}

onMounted(() => {
  if (token.value) loadView();
  startBubbles();
});

onUnmounted(() => {
  if (bubbleCleanup) bubbleCleanup();
});

watch(view, (v) => {
  location.hash = '#/' + v;
  loadView();
});
</script>

<template>
  <div class="shell">
    <div class="wallpaper" :style="{ backgroundImage: wallpaperUrl() }" aria-hidden="true"></div>
    <aside v-if="token" class="side">
      <div class="brand"><span class="logo-mark"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3.2s6.2 6.6 6.2 10.6a6.2 6.2 0 0 1-12.4 0C5.8 9.8 12 3.2 12 3.2z"/><path d="M9.6 13.6a2.6 2.6 0 0 0 2.6 2.6"/></svg></span><span class="brand-text">Project Girlfriend<span class="brand-sub">FURINA · 记忆控制台</span></span></div>
      <div class="ornament"><span class="orn-line"></span><span class="orn-gem">✦</span><span class="orn-line"></span></div>
      <nav>
        <button
          v-for="[key, label] in navItems"
          :key="key"
          :class="{ active: view === key }"
          @click="view = key"
        >
          <svg class="nav-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor"
               stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
            <path :d="icons[key]" />
          </svg>
          <span>{{ label }}</span>
        </button>
      </nav>
      <div class="who">
        <div class="who-name">{{ username }}</div>
        <button class="logout" @click="logout()">退出</button>
      </div>
    </aside>

    <canvas ref="canvasRef" class="bubble-canvas" aria-hidden="true"></canvas>

    <main class="main">
      <header v-if="token" class="topbar">
        <h1>{{ titles[view] || '管理后台' }}</h1>
        <div class="topbar-actions">
          <span class="sub">{{ lastUpdated ? '更新于 ' + lastUpdated : '' }}</span>
          <button class="ghost" @click="refresh">刷新</button>
        </div>
      </header>

      <div v-if="error" class="banner err">{{ error }}</div>
      <div v-if="okMsg" class="banner ok">{{ okMsg }}</div>

      <section v-if="!token" class="login">
        <div class="logo"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3.2s6.2 6.6 6.2 10.6a6.2 6.2 0 0 1-12.4 0C5.8 9.8 12 3.2 12 3.2z"/><path d="M9.6 13.6a2.6 2.6 0 0 0 2.6 2.6"/></svg></div>
        <h1>Project Girlfriend</h1>
        <p class="hint"><span class="crown">♛</span> 永无谢幕的沙龙 · 仅限所有者</p>
        <label>用户名<input v-model="loginForm.username" autocomplete="username" /></label>
        <label>密码<input v-model="loginForm.password" type="password" autocomplete="current-password" @keyup.enter="login" /></label>
        <button class="primary block" @click="login">登录</button>
      </section>

      <section v-else-if="loading" class="loading">
          <span class="drops"><i></i><i></i><i></i></span>
          <span>加载中…</span>
        </section>

      <template v-else>
        <section v-if="view === 'overview'">
          <div class="cards">
            <div class="card">
              <div class="k">系统</div>
              <div class="v" :class="healthy ? 'up' : 'down'">{{ health?.status || '—' }}</div>
              <div class="sub">版本 {{ health?.version }}</div>
            </div>
            <div class="card">
              <div class="k">数据库</div>
              <div class="v">{{ health?.components?.database || '—' }}</div>
            </div>
            <div class="card">
              <div class="k">大模型</div>
              <div class="v">{{ health?.components?.llm || '—' }}</div>
            </div>
            <div class="card">
              <div class="k">QQ 网关</div>
              <div class="v">{{ gateway?.connected ? '已连接' : '未连接' }}</div>
              <div class="sub">{{ gateway?.type }} · {{ gateway?.selfId || '—' }}</div>
            </div>
          </div>
          <p class="hint">已运行 {{ health?.uptimeSeconds }} 秒 · {{ health?.timestamp }}</p>

          <div v-if="usage" class="cards" style="margin-top: 14px;">
            <div class="card">
              <div class="k">近 {{ usage.days }} 天模型调用</div>
              <div class="v">{{ usage.totalRequests }}</div>
              <div class="sub">次</div>
            </div>
            <div class="card">
              <div class="k">近 {{ usage.days }} 天 Token</div>
              <div class="v">{{ usage.totalTokens }}</div>
              <div class="sub">prompt + completion</div>
            </div>
          </div>
        </section>

        <section v-else-if="view === 'persona' && persona">
          <div class="card">
            <div class="row between">
              <strong>{{ persona.name }}</strong>
              <div class="row">
                <span class="tag">v{{ persona.version }}</span>
                <span class="tag" :class="persona.enabled ? '' : 'warn'">{{ persona.enabled ? '启用中' : '已停用' }}</span>
              </div>
            </div>
            <div class="row" style="margin-top: 10px; flex-wrap: wrap;">
              <span v-for="t in persona.config.traits" :key="t" class="tag">{{ t }}</span>
            </div>
            <p class="sub" style="margin-top: 10px; white-space: pre-wrap;">{{ persona.config.background }}</p>
            <div class="row" style="margin-top: 10px;">
              <span class="tag">回复长度 {{ persona.config.replyLength }}</span>
              <span class="tag">表情 {{ persona.config.emojiLevel }}</span>
              <span class="tag">主动性 {{ persona.config.proactiveness }}</span>
            </div>
            <p class="hint" style="margin-top: 10px;">
              角色内容通过下方的「角色定义」导入并激活管理，旧的字段编辑表单已移除。
            </p>
          </div>

          <div class="card">
            <div class="row between">
              <strong>角色切换</strong>
              <span class="sub">同一时刻只有一个活动角色</span>
            </div>
            <div v-for="p in allPersonas" :key="p.publicId" class="row between"
                 style="border-top: 1px solid var(--border-soft); padding-top: 8px; margin-top: 8px;">
              <div>
                <span class="tag" :class="p.enabled ? '' : 'warn'">{{ p.enabled ? '活动中' : '已停用' }}</span>
                <strong style="margin-left: 6px;">{{ p.name }}</strong>
                <span class="sub">v{{ p.version }}</span>
              </div>
              <button v-if="!p.enabled" class="mini ghost" @click="switchPersona(p.publicId)">切换为当前</button>
            </div>
          </div>

          <div class="card">
            <div class="row between">
              <strong>角色定义</strong>
              <span class="sub">导入只生成待激活版本，激活后才生效</span>
            </div>

            <div v-if="defCurrent" class="card" style="margin-top: 10px;">
              <div class="row between">
                <div>
                  <span class="tag">当前 v{{ defCurrent.versionNumber }}</span>
                  <span class="tag warn">{{ defCurrent.sourceFormat }}</span>
                  <span class="sub">{{ defCurrent.sections.length }} 章 · 已知 {{ defCurrent.sections.filter((s) => s.known).length }} · 自定义 {{ defCurrent.sections.filter((s) => !s.known).length }}</span>
                </div>
                <span class="sub">{{ defCurrent.activatedAt }}</span>
              </div>
              <div class="row" style="margin-top: 8px; flex-wrap: wrap;">
                <span v-for="s in defCurrent.sections" :key="s.key + s.order"
                      class="tag" :class="s.known ? '' : 'warn'">
                  {{ s.known ? labelOf(s.key) : '未知:' + s.title }}
                </span>
              </div>
            </div>
            <p v-else class="hint">还没有生效的角色定义。</p>

            <div class="grid" style="margin-top: 10px;">
              <label>格式
                <select v-model="defFormat">
                  <option value="MARKDOWN">Markdown</option>
                  <option value="JSON">JSON</option>
                  <option value="YAML">YAML</option>
                </select>
              </label>
              <label>备注（可空）<input v-model="defNote" placeholder="例如：陈思宁 v1" /></label>
            </div>
            <label>定义内容
              <textarea v-model="defContent" rows="10"
                        placeholder="# 身份&#10;名字：陈思宁&#10;&#10;## 人格特征&#10;温柔、倔强、爱较真"></textarea>
            </label>
            <div class="row" style="flex-wrap: wrap;">
              <button class="primary" @click="importDefinition">导入定义</button>
              <button class="ghost mini" @click="validateDefinition">仅校验</button>
              <button class="ghost mini" @click="previewDefinition">查看注入预览</button>
              <span class="sub">{{ defHint }}</span>
            </div>

            <div v-if="defPreview" style="margin-top: 10px;">
              <div class="row between">
                <strong>实际注入 Prompt 的内容</strong>
                <button class="ghost mini" @click="defPreview = ''">收起</button>
              </div>
              <pre class="definition-preview">{{ defPreview }}</pre>
            </div>

            <h3>版本历史（{{ defVersions.length }}）</h3>
            <div v-for="v in defVersions" :key="v.publicId" class="row between" style="border-top: 1px solid var(--border-soft); padding-top: 8px;">
              <div>
                <span class="tag">v{{ v.versionNumber }}</span>
                <span class="tag" :class="v.status === 'ACTIVE' ? '' : 'warn'">{{ v.status }}</span>
                <span class="sub">{{ v.sourceFormat }} · {{ v.sectionCount }} 章节 · {{ v.createdAt }}</span>
              </div>
              <button v-if="v.status !== 'ACTIVE'" class="mini ghost" @click="activateDefinition(v.publicId)">激活</button>
            </div>
            <p v-if="!defVersions.length" class="hint">还没有定义版本。</p>
          </div>
        </section>

        <section v-else-if="view === 'conversations'">
          <div class="row between" style="margin-bottom: 12px;">
            <span class="sub">聊天记录只读；「清空上下文」会让下一条消息从空白开始。</span>
            <button class="ghost" @click="resetContext">清空上下文</button>
          </div>
          <div class="split">
            <ul class="list">
              <li v-for="c in conversations" :key="c.publicId" :class="{ active: c.publicId === activeConversation }" @click="loadMessages(c.publicId)">
                <div class="row between" style="margin: 0;">
                  <span>会话 {{ c.publicId.slice(0, 8) }}</span>
                  <button class="mini ghost" @click.stop="archiveConversation(c.publicId)">归档</button>
                </div>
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
          <div v-if="memError" class="banner err">
            {{ memError }}
            <button class="mini" style="margin-left: 10px;" @click="loadMemoryAdmin()">重试</button>
          </div>
          <p v-else-if="memLoading && !memStats" class="hint">正在连接记忆服务…</p>

          <div v-if="memStats" class="cards">
            <div class="card"><div class="k">待审核</div><div class="v">{{ memStats.pending }}</div></div>
            <div class="card"><div class="k">已生效</div><div class="v">{{ memStats.approved }}</div></div>
            <div class="card"><div class="k">向量点</div><div class="v">{{ memStats.points }}</div></div>
            <div class="card"><div class="k">死信</div><div class="v" :class="memStats.outboxDead ? 'down' : ''">{{ memStats.outboxDead }}</div></div>
          </div>

          <div class="row" style="margin-top: 12px;">
            <button class="mini" :class="{ primary: memFilter === 'pending_review' }" @click="setMemFilter('pending_review')">待审核</button>
            <button class="mini" :class="{ primary: memFilter === 'approved' }" @click="setMemFilter('approved')">已生效</button>
            <button class="mini" :class="{ primary: memFilter === 'rejected' }" @click="setMemFilter('rejected')">已拒绝</button>
            <button class="mini" :class="{ primary: memFilter === '' }" @click="setMemFilter('')">全部</button>
            <span class="sub">共 {{ memRecords.length }} 条</span>
            <button class="mini ghost" style="margin-left: auto; color: var(--danger); border-color: rgba(255,107,129,.35);" @click="purgeAllMemories">清空所有记忆</button>
          </div>

          <div v-for="m in memRecords" :key="m.public_id" class="card">
            <div class="row between">
              <div>
                <span class="tag">{{ m.category }}</span>
                <span class="tag" :class="m.status === 'approved' ? '' : 'warn'">{{ m.status }}</span>
                <span v-if="m.conflict_with" class="tag warn">可能冲突</span>
                <span class="sub">v{{ m.current_version }} · {{ m.source_type }}</span>
              </div>
              <div class="row">
                <button class="mini ghost" @click="openTimeline(m.public_id)">时间线</button>
                <button class="mini ghost" @click="editMemory(m)">编辑</button>
                <button v-if="m.status === 'pending_review'" class="mini" @click="reviewMemory(m.public_id, 'approve')">通过</button>
                <button v-if="m.status === 'pending_review'" class="mini ghost" @click="reviewMemory(m.public_id, 'reject')">拒绝</button>
              </div>
            </div>
            <div class="grow">{{ m.content }}</div>
            <div class="sub">{{ m.created_at }}</div>
          </div>
          <p v-if="!memRecords.length" class="hint">该状态下没有记忆。</p>

          <div v-if="memTimeline" class="card">
            <div class="row between">
              <strong>时间线：{{ memTimeline.record?.public_id }}</strong>
              <button class="mini ghost" @click="memTimeline = null">关闭</button>
            </div>
            <div class="grow">{{ memTimeline.record?.content }}</div>
            <h3>版本</h3>
            <div v-for="v in memTimeline.versions" :key="v.version_number" class="sub">
              v{{ v.version_number }} · {{ v.change_type }} · {{ v.approval_status }} · {{ v.created_at }}
            </div>
            <h3>审核</h3>
            <div v-for="(r, i) in memTimeline.reviews" :key="i" class="sub">
              {{ r.decision }} by {{ r.reviewer_id }} · {{ r.reason }} · {{ r.created_at }}
            </div>
          </div>

          <template v-if="deadEvents.length">
            <h3>死信（{{ deadEvents.length }}）</h3>
            <div v-for="d in deadEvents" :key="d.event_id" class="card row">
              <span class="tag warn">{{ d.event_type }}</span>
              <span class="grow sub">{{ d.last_error }}</span>
              <span class="sub">重试 {{ d.retry_count }} 次</span>
            </div>
            <button class="mini" @click="retryDeadEvents">全部重试</button>
          </template>
        </section>

        <section v-else-if="view === 'models'">
          <div class="card">
            <h3>添加模型</h3>
            <div class="grid">
              <label>名称<input v-model="newProvider.name" placeholder="例如 deepseek" /></label>
              <label>Base URL<input v-model="newProvider.baseUrl" /></label>
              <label>模型名<input v-model="newProvider.model" /></label>
              <label>API Key<input v-model="newProvider.apiKey" type="password" placeholder="只提交一次，不会回显" /></label>
            </div>
            <button class="primary" @click="createProvider">添加</button>
          </div>
          <div v-for="p in providers" :key="p.publicId" class="card">
            <div class="row between">
              <strong>{{ p.name }}</strong>
              <span class="tag" :class="p.enabled ? '' : 'warn'">{{ p.enabled ? '启用' : '停用' }}</span>
            </div>
            <div class="grid">
              <label>Base URL<input v-model="p.baseUrl" /></label>
              <label>模型名<input v-model="p.model" /></label>
            </div>
            <div class="row">
              <label class="inline"><input type="checkbox" v-model="p.enabled" /> 启用</label>
              <button class="primary mini" @click="saveProvider(p)">保存</button>
              <span class="sub">Key：{{ p.apiKeyMasked }} · 超时 {{ p.timeoutMs }}ms · 重试 {{ p.maxRetries }}</span>
            </div>
          </div>
        </section>

        <section v-else-if="view === 'tasks'">
          <div class="card">
            <div class="row between">
              <strong>新建任务</strong>
              <span class="tag" :class="globalPaused ? 'warn' : ''">{{ globalPaused ? '全局已暂停' : '全局运行中' }}</span>
            </div>
            <div class="grid">
              <label>频率
                <select v-model="newTask.type">
                  <option value="DAILY">每天</option><option value="WEEKLY">每周</option><option value="ONCE">一次性</option>
                </select>
              </label>
              <label v-if="newTask.type === 'WEEKLY'">星期
                <select v-model="newTask.weekday">
                  <option value="MON">周一</option><option value="TUE">周二</option><option value="WED">周三</option>
                  <option value="THU">周四</option><option value="FRI">周五</option><option value="SAT">周六</option><option value="SUN">周日</option>
                </select>
              </label>
              <label v-if="newTask.type !== 'ONCE'">时间<input v-model="newTask.time" type="time" /></label>
              <label v-else>发送时间<input v-model="newTask.runAt" type="datetime-local" :placeholder="defaultRunAt()" /></label>
            </div>
            <label>消息内容<input v-model="newTask.messageTemplate" placeholder="固定模板；AI 模式下作为兜底" /></label>
            <div class="grid">
              <label>消息来源
                <select v-model="newTask.generationMode">
                  <option value="TEMPLATE">固定模板</option>
                  <option value="AI">AI 生成（按人格和最近聊天写）</option>
                </select>
              </label>
              <label v-if="newTask.generationMode === 'AI'">这次想表达什么（可空）
                <input v-model="newTask.aiPrompt" placeholder="例如：关心一下他最近的项目进度" />
              </label>
            </div>
            <div class="row">
              <button class="primary" @click="createTask">创建任务</button>
              <button class="ghost mini" @click="toggleGlobalPause">{{ globalPaused ? '恢复全局发送' : '全局暂停' }}</button>
              <span class="sub">每日上限</span>
              <input v-model="limitDraft" class="limit-input" inputmode="numeric" />
              <button class="mini" @click="saveLimit">保存上限</button>
            </div>
            <div class="grid" style="margin-top: 8px;">
              <label>静默开始（休眠）<input v-model="quietStart" type="time" /></label>
              <label>静默结束（醒来）<input v-model="quietEnd" type="time" /></label>
              <div style="display: flex; align-items: flex-end;">
                <button class="mini" @click="saveQuietHours">保存静默时段</button>
              </div>
            </div>
          </div>

          <div v-for="t in tasks" :key="t.publicId" class="card">
            <div class="row between">
              <div>
                <span class="tag">{{ describeSchedule(t) }}</span>
                <span class="tag" :class="t.generationMode === 'AI' ? '' : 'warn'">{{ t.generationMode === 'AI' ? 'AI 生成' : '固定模板' }}</span>
                <span class="tag" :class="taskStatus(t) === '运行中' ? '' : 'warn'">{{ taskStatus(t) }}</span>
              </div>
              <div class="row">
                <button v-if="t.enabled" class="mini ghost" @click="taskAction(t, t.paused ? 'resume' : 'pause')">
                  {{ t.paused ? '恢复' : '暂停' }}
                </button>
                <button class="mini ghost" @click="loadTaskLogs(t)">日志</button>
                <button class="mini ghost" @click="taskAction(t, 'delete')">删除</button>
              </div>
            </div>
            <div class="grow">{{ t.messageTemplate }}</div>
            <div class="sub">下次：{{ t.nextRunAt || '—' }} · 上次：{{ t.lastRunAt || '—' }}</div>
            <div v-if="taskLogs[t.publicId]" class="logs">
              <div v-for="(l, i) in taskLogs[t.publicId]" :key="i">{{ l.createdAt }} · {{ l.status }} {{ l.reason || '' }}</div>
              <div v-if="!taskLogs[t.publicId].length" class="sub">暂无执行记录</div>
            </div>
          </div>
          <p v-if="!tasks.length" class="hint">还没有任务。</p>
        </section>

        <section v-else-if="view === 'account'">
          <div class="card" style="max-width: 420px;">
            <h3>修改密码</h3>
            <label>当前密码<input v-model="passwordForm.currentPassword" type="password" autocomplete="current-password" /></label>
            <label>新密码（至少 10 位）<input v-model="passwordForm.newPassword" type="password" autocomplete="new-password" /></label>
            <button class="primary" @click="changePassword">修改密码</button>
            <p class="hint" style="margin-top: 12px;">修改成功后需要用新密码重新登录。</p>
          </div>
        </section>

        <section v-else-if="view === 'audit'">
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
          <p v-if="!audit.length" class="hint">暂无审计记录。</p>
        </section>
      </template>
    </main>
  </div>
</template>


<style>
/* ═══════════════════════════════════════════════════════════════
   Project Girlfriend · 暗色后台
   配色取自芙宁娜：深海蓝底、水色高光、金色点缀
   ═══════════════════════════════════════════════════════════════ */
:root {
  --bg: #070d18;
  --bg-soft: #0b1424;
  --surface: #101a2c;
  --surface-2: #16233a;
  --border: #21304a;
  --border-soft: #1a2740;
  --text: #e8eefb;
  --muted: #8ba0bf;
  --accent: #5fd3e8;
  --accent-2: #4a8dff;
  --accent-soft: rgba(95, 211, 232, .12);
  --gold: #f2c879;
  --gold-soft: rgba(242, 200, 121, .14);
  --danger: #ff6b81;
  --ok: #46d39a;
  --r-sm: 6px;
  --r: 10px;
  --r-lg: 12px;
  --shadow-sm: 0 1px 2px rgba(0, 0, 0, .35);
  --shadow-md: 0 10px 30px rgba(0, 0, 0, .45);
  color-scheme: dark;
}

* { box-sizing: border-box; }

body {
  margin: 0;
  font-family: system-ui, -apple-system, 'Segoe UI', 'PingFang SC', 'Microsoft YaHei', sans-serif;
  color: var(--text);
  background:
    radial-gradient(1100px 520px at 105% -12%, rgba(95, 211, 232, .14) 0%, transparent 58%),
    radial-gradient(900px 480px at -8% 108%, rgba(74, 141, 255, .13) 0%, transparent 55%),
    radial-gradient(600px 300px at 50% 0%, rgba(242, 200, 121, .06) 0%, transparent 60%),
    var(--bg);
  background-attachment: fixed;
  -webkit-font-smoothing: antialiased;
}

.shell { display: flex; min-height: 100vh; position: relative; z-index: 1; }

/* ── 侧栏 ───────────────────────────────────────────── */
.side {
  width: 228px;
  padding: 18px 12px;
  display: flex; flex-direction: column; gap: 20px;
  background: linear-gradient(180deg, #060c16 0%, #0a1526 100%);
  border-right: 1px solid var(--border-soft);
  box-shadow: 4px 0 30px rgba(0, 0, 0, .35);
}
.brand { display: flex; align-items: center; gap: 10px; font-weight: 650; font-size: 13.5px; color: #f4f8ff; letter-spacing: -.2px; }
.logo-mark {
  width: 30px; height: 30px; border-radius: 9px;
  display: grid; place-items: center;
  background: linear-gradient(140deg, var(--accent), var(--accent-2));
  box-shadow: 0 5px 16px rgba(95, 211, 232, .35);
  color: #04121c;
}
.logo-mark svg { width: 17px; height: 17px; }
.brand-text { line-height: 1.2; }
.brand-sub { display: block; font-size: 10px; font-weight: 500; color: var(--gold); letter-spacing: .6px; opacity: .85; }

.side nav { display: flex; flex-direction: column; gap: 3px; }
.side nav button {
  display: flex; align-items: center; gap: 10px;
  padding: 9px 11px; border: 0; border-radius: var(--r);
  background: transparent; color: #8ea3c2;
  font: inherit; font-size: 13px; font-weight: 500; text-align: left;
  cursor: pointer; transition: background .15s, color .15s;
  position: relative;
}
.side nav button:hover { background: rgba(95, 211, 232, .08); color: #dbe8ff; }
.side nav button.active {
  background: linear-gradient(90deg, rgba(95, 211, 232, .18), rgba(74, 141, 255, .12));
  color: #fff;
  box-shadow: inset 0 0 0 1px rgba(95, 211, 232, .25);
}
.side nav button.active::before {
  content: ''; position: absolute; left: 0; top: 50%; transform: translateY(-50%);
  width: 2px; height: 18px; border-radius: 2px;
  background: linear-gradient(180deg, var(--gold), var(--accent));
  box-shadow: 0 0 10px rgba(242, 200, 121, .6);
}
.nav-icon { width: 17px; height: 17px; flex: 0 0 auto; opacity: .9; }

.who { margin-top: 8px; padding-top: 12px; border-top: 1px solid var(--border-soft);
  display: flex; align-items: center; justify-content: space-between; gap: 8px; }
.who-name { font-size: 11.5px; color: var(--muted); }
.logout {
  border: 1px solid rgba(95, 211, 232, .35); background: rgba(95, 211, 232, .07);
  color: #cfe9f5; border-radius: 999px; padding: 4px 11px; font-size: 11.5px; cursor: pointer;
  transition: background .15s, border-color .15s;
}
.logout:hover { background: rgba(95, 211, 232, .16); border-color: var(--accent); }

/* ── 主区域 ─────────────────────────────────────────── */
.main { flex: 1; padding: 0 28px 40px; max-width: 1160px; }
.topbar {
  position: sticky; top: 0; z-index: 5;
  display: flex; align-items: center; justify-content: space-between;
  padding: 18px 0 12px; margin-bottom: 6px;
  background: linear-gradient(var(--bg) 70%, rgba(7, 13, 24, 0));
}
.topbar h1 {
  margin: 0; font-size: 19px; font-weight: 650; letter-spacing: -.3px;
  padding-bottom: 6px; position: relative; padding-left: 18px;
}
.topbar h1::before {
  content: '✦'; position: absolute; left: 0; top: 1px;
  color: var(--gold); font-size: 12px; opacity: .9;
  text-shadow: 0 0 10px rgba(242, 200, 121, .55);
}
.topbar h1::after {
  content: ''; position: absolute; left: 0; bottom: 0; width: 34px; height: 2px;
  border-radius: 2px; background: linear-gradient(90deg, var(--accent), var(--gold));
}
.topbar-actions { display: flex; align-items: center; gap: 10px; }

/* ── 卡片 ───────────────────────────────────────────── */
.card {
  background: linear-gradient(180deg, var(--surface) 0%, var(--surface-2) 140%);
  border: 1px solid var(--border);
  border-radius: var(--r);
  padding: 16px; margin-bottom: 12px;
  box-shadow: var(--shadow-sm);
  transition: border-color .16s, box-shadow .16s, transform .16s;
}
.card:hover { border-color: rgba(95, 211, 232, .35); box-shadow: var(--shadow-md); }
.cards { display: grid; grid-template-columns: repeat(auto-fit, minmax(190px, 1fr)); gap: 12px; }
.k { font-size: 11.5px; color: var(--muted); letter-spacing: .2px; }
.v { font-size: 24px; font-weight: 700; letter-spacing: -.5px; margin-top: 5px; font-variant-numeric: tabular-nums; }
.v.up { color: var(--ok); } .v.down { color: var(--danger); }
.sub { font-size: 11.5px; color: var(--muted); }
.hint { font-size: 12.5px; color: var(--muted); }
.grow { flex: 1; }

/* ── 按钮 ───────────────────────────────────────────── */
button {
  font: inherit; font-size: 13px; font-weight: 550;
  border: 1px solid var(--border); border-radius: var(--r-sm);
  background: var(--surface-2); color: var(--text);
  padding: 7px 13px; cursor: pointer;
  transition: background .15s, border-color .15s, transform .08s, box-shadow .15s;
}
button:hover { background: #1c2b45; border-color: #2b3f60; }
button:active { transform: translateY(1px); }
button.primary {
  background: linear-gradient(135deg, var(--accent), var(--accent-2));
  border-color: transparent; color: #04121c; font-weight: 700;
  box-shadow: 0 6px 18px rgba(95, 211, 232, .22);
}
button.primary:hover { filter: brightness(1.06); }
button.ghost { background: transparent; }
button.mini { padding: 4px 9px; font-size: 12px; border-radius: 5px; }
button.block { width: 100%; }
button:disabled { opacity: .5; cursor: not-allowed; }

/* ── 表单 ───────────────────────────────────────────── */
label { display: block; margin-bottom: 11px; font-size: 12px; color: var(--muted); font-weight: 550; }
input, textarea, select {
  width: 100%; margin-top: 5px; padding: 8px 11px;
  font: inherit; font-size: 13px; color: var(--text);
  background: #0b1524; border: 1px solid var(--border); border-radius: var(--r-sm);
  transition: border-color .15s, box-shadow .15s;
}
input:hover, textarea:hover, select:hover { border-color: #2b3f60; }
input:focus, textarea:focus, select:focus {
  outline: none; border-color: var(--accent);
  box-shadow: 0 0 0 3px rgba(95, 211, 232, .14);
}
input::placeholder, textarea::placeholder { color: #5d738f; }
select option { background: #0b1524; }
label.inline { display: inline-flex; align-items: center; gap: 6px; margin: 0; }
label.inline input { width: auto; margin: 0; }
.limit-input { width: 110px !important; min-width: 0 !important; margin: 0 !important; }

/* ── 标签与提示 ─────────────────────────────────────── */
.tag {
  display: inline-block; border-radius: 5px; padding: 2px 8px;
  font-size: 11px; font-weight: 600; margin-right: 6px;
  background: var(--accent-soft); color: var(--accent);
  border: 1px solid rgba(95, 211, 232, .22);
}
.tag.warn { background: var(--gold-soft); color: var(--gold); border-color: rgba(242, 200, 121, .28); }
.banner { padding: 9px 13px; border-radius: var(--r-sm); margin-bottom: 12px; font-size: 12.5px; }
.banner.err { background: rgba(255, 107, 129, .1); color: var(--danger); border: 1px solid rgba(255, 107, 129, .3); }
.banner.ok { background: rgba(70, 211, 154, .1); color: var(--ok); border: 1px solid rgba(70, 211, 154, .28); }

/* ── 布局工具 ───────────────────────────────────────── */
.row { display: flex; gap: 8px; align-items: center; margin-bottom: 8px; flex-wrap: wrap; }
.row.between { justify-content: space-between; }
.row > input:not(.grow), .row > select { width: auto; min-width: 140px; flex: 0 0 auto; margin-top: 0; }
.row > input.grow { width: auto; flex: 1 1 220px; margin-top: 0; }
.grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(210px, 1fr)); gap: 0 12px; }
.split { display: grid; grid-template-columns: 240px 1fr; gap: 14px; }

/* ── 会话与消息 ─────────────────────────────────────── */
.list { list-style: none; margin: 0; padding: 0; }
.list li {
  padding: 11px; margin-bottom: 8px; cursor: pointer;
  background: var(--surface); border: 1px solid var(--border); border-radius: var(--r);
  transition: border-color .15s, box-shadow .15s;
}
.list li:hover { border-color: #2b3f60; }
.list li.active { border-color: var(--accent); box-shadow: 0 0 0 3px rgba(95, 211, 232, .12); }
.messages { max-height: 68vh; overflow: auto; padding-right: 4px; }
.msg {
  background: var(--surface); border: 1px solid var(--border);
  border-radius: var(--r); padding: 11px 13px; margin-bottom: 8px;
}
.msg.user { border-left: 2px solid var(--accent-2); }
.msg.assistant { border-left: 2px solid var(--accent); }
.msg .role { font-size: 10px; font-weight: 700; letter-spacing: .8px; text-transform: uppercase; color: var(--muted); }
.msg .text { white-space: pre-wrap; margin: 5px 0; font-size: 13px; line-height: 1.6; }

/* ── 表格 ───────────────────────────────────────────── */
table { width: 100%; border-collapse: separate; border-spacing: 0; font-size: 12.5px;
  background: var(--surface); border: 1px solid var(--border); border-radius: var(--r); overflow: hidden; }
th, td { text-align: left; padding: 10px 12px; border-bottom: 1px solid var(--border-soft); vertical-align: top; }
th { background: #0c1626; font-size: 11px; text-transform: uppercase; letter-spacing: .5px; color: var(--muted); }
tbody tr:hover { background: rgba(95, 211, 232, .04); }

/* ── 登录 ───────────────────────────────────────────── */
.login {
  max-width: 350px; margin: 12vh auto; padding: 34px 28px; text-align: center;
  background: linear-gradient(180deg, #0d1828, #0a1422);
  border-radius: var(--r-lg);
  border: 1px solid transparent;
  background-image: linear-gradient(#0d1828, #0a1422), linear-gradient(135deg, var(--accent), var(--gold));
  background-origin: border-box; background-clip: padding-box, border-box;
  box-shadow: 0 24px 60px rgba(0, 0, 0, .55);
}
.login .logo {
  width: 50px; height: 50px; margin: 0 auto 14px; border-radius: 14px;
  display: grid; place-items: center;
  background: linear-gradient(140deg, var(--accent), var(--accent-2));
  box-shadow: 0 12px 30px rgba(95, 211, 232, .35);
  color: #04121c;
}
.login .logo svg { width: 26px; height: 26px; }
.login h1 { margin: 0 0 4px; font-size: 18px; letter-spacing: -.3px; }
.login .hint { margin: 0 0 18px; }
.login label { text-align: left; }

.loading { padding: 28px 0; color: var(--muted); font-size: 13px; }
.logs { margin-top: 8px; font-size: 12px; color: var(--muted); }

/* 滚动条 */
::-webkit-scrollbar { width: 8px; height: 8px; }
::-webkit-scrollbar-track { background: transparent; }
::-webkit-scrollbar-thumb { background: #24354f; border-radius: 4px; }
::-webkit-scrollbar-thumb:hover { background: #2f4462; }

/* ── 响应式 ─────────────────────────────────────────── */
@media (max-width: 900px) {
  .side { width: 100%; flex-direction: row; align-items: center; padding: 10px 12px; gap: 8px; }
  .brand { display: none; }
  .side nav { flex-direction: row; gap: 4px; overflow-x: auto; }
  .side nav button span { display: none; }
  .side nav button { padding: 8px 10px; }
  .side nav button.active::before { display: none; }
  .who { margin: 0 0 0 auto; border: 0; padding: 0; }
  .main { padding: 0 14px 28px; }
  .split { grid-template-columns: 1fr; }
}

/* ═══════════════ 芙宁娜装饰 ═══════════════ */

/* 品牌下的金色花纹 */
.ornament { display: flex; align-items: center; gap: 8px; padding: 0 4px; }
.orn-line { flex: 1; height: 1px; background: linear-gradient(90deg, transparent, rgba(242, 200, 121, .45), transparent); }
.orn-gem { color: var(--gold); font-size: 10px; text-shadow: 0 0 10px rgba(242, 200, 121, .65); }

/* 水滴加载 */
.loading { display: flex; align-items: center; gap: 10px; }
.drops { display: inline-flex; gap: 5px; }
.drops i {
  width: 8px; height: 11px; border-radius: 50% 50% 50% 50% / 62% 62% 38% 38%;
  background: linear-gradient(180deg, var(--accent), var(--accent-2));
  animation: dropJump 1.1s ease-in-out infinite;
}
.drops i:nth-child(2) { animation-delay: .15s; }
.drops i:nth-child(3) { animation-delay: .3s; }
@keyframes dropJump {
  0%, 100% { transform: translateY(0); opacity: .55; }
  50% { transform: translateY(-7px); opacity: 1; }
}

/* 皇冠与沙龙文案 */
.crown { color: var(--gold); text-shadow: 0 0 12px rgba(242, 200, 121, .6); }

/* 主按钮水面反光 */
button.primary { position: relative; overflow: hidden; }
button.primary::after {
  content: ''; position: absolute; top: 0; left: -60%; width: 40%; height: 100%;
  background: linear-gradient(100deg, transparent, rgba(255,255,255,.45), transparent);
  transform: skewX(-18deg); transition: left .6s ease;
}
button.primary:hover::after { left: 120%; }

/* 顶栏水光线 */
.topbar::after {
  content: ''; position: absolute; left: 0; right: 0; bottom: 0; height: 1px;
  background: linear-gradient(90deg, transparent, rgba(95,211,232,.28), rgba(242,200,121,.2), transparent);
}

/* ═══════════════ 更浓的芙宁娜：全屏舞台边框 ═══════════════ */
body::before {
  content: ''; position: fixed; inset: 8px; z-index: 60; pointer-events: none;
  border-radius: 16px;
  border: 1px solid rgba(242, 200, 121, .20);
  box-shadow:
    inset 0 0 80px rgba(95, 211, 232, .07),
    inset 0 0 0 1px rgba(95, 211, 232, .05);
}
body::after {
  content: ''; position: fixed; inset: 8px; z-index: 60; pointer-events: none;
  border-radius: 16px;
  background:
    radial-gradient(140px 140px at 0 0, rgba(242, 200, 121, .16), transparent 70%),
    radial-gradient(140px 140px at 100% 0, rgba(242, 200, 121, .16), transparent 70%),
    radial-gradient(180px 180px at 0 100%, rgba(95, 211, 232, .13), transparent 72%),
    radial-gradient(180px 180px at 100% 100%, rgba(95, 211, 232, .13), transparent 72%);
}

/* 侧栏水波加高，更像水面 */

/* 品牌徽记：金环 + 呼吸光 */
.logo-mark {
  box-shadow:
    0 5px 16px rgba(95, 211, 232, .35),
    0 0 0 1px rgba(242, 200, 121, .35),
    0 0 18px rgba(95, 211, 232, .25);
}

/* 花纹宝石呼吸 */
.orn-gem { animation: gemPulse 3.8s ease-in-out infinite; }
@keyframes gemPulse {
  0%, 100% { opacity: .55; transform: scale(.9); }
  50% { opacity: 1; transform: scale(1.15); }
}

/* 标题下的金线轻微流动 */
.topbar h1::after {
  background: linear-gradient(90deg, var(--accent), var(--gold), var(--accent));
  background-size: 200% 100%;
  animation: lineFlow 5s linear infinite;
}
@keyframes lineFlow {
  from { background-position: 0% 0; }
  to { background-position: 200% 0; }
}

/* 气泡更少更淡（数量已由模板控制） */

/* ═══════════════ 布局微调 + 剪影 ═══════════════ */

/* 1) 导航图标往里收 */
.side { position: relative; border-right: 0; }
.side nav { padding-left: 6px; }
.side nav button { padding: 9px 12px 9px 20px; }
.side nav button.active::before { left: 6px; }
.brand { padding-left: 6px; }

/* 2) 侧栏与主内容的分割线改为上下一段，不再通到底 */
.side::after {
  content: ''; position: absolute; right: 0; top: 7%; bottom: 7%; width: 1px;
  background: linear-gradient(180deg,
    transparent,
    rgba(95, 211, 232, .22) 18%,
    rgba(242, 200, 121, .16) 82%,
    transparent);
  pointer-events: none;
}

/* 水波放底部 */

/* ═══════════════ 壁纸背景 ═══════════════ */
.wallpaper {
  position: fixed; inset: 0; z-index: 0; pointer-events: none;
  background-size: cover;
  background-position: center 32%;
  background-repeat: no-repeat;
  background-attachment: fixed;
}
.wallpaper::after {
  content: ''; position: absolute; inset: 0;
  background:
    linear-gradient(180deg, rgba(5, 10, 20, .06) 0%, rgba(5, 10, 20, .16) 55%, rgba(5, 10, 20, .38) 100%),
    linear-gradient(90deg, rgba(5, 10, 20, .34) 0%, rgba(5, 10, 20, .02) 42%, rgba(5, 10, 20, .06) 100%);
}
.shell { position: relative; z-index: 1; background: transparent; }
.side {
  background: linear-gradient(180deg, rgba(6, 12, 22, .70) 0%, rgba(10, 21, 38, .80) 100%);
  backdrop-filter: blur(8px) saturate(1.15);
}

/* ═══════════════ 顶栏通栏 + 壁纸层级修正 ═══════════════ */

/* 1) 主区域不再限宽，顶栏背景/分隔线可以铺到最右；
      内容仍限制在 1080px，避免卡片过宽 */
.main { max-width: none; }
.main > section,
.main > .banner,
.main > .loading { max-width: 1080px; }

/* 顶栏抵消 main 的左右内边距，背景铺满整宽 */
.topbar {
  margin-left: -28px;
  margin-right: -28px;
  padding: 18px 28px 12px;
  background: linear-gradient(180deg,
    rgba(7, 13, 24, .88) 0%,
    rgba(7, 13, 24, .58) 70%,
    rgba(7, 13, 24, 0) 100%);
  backdrop-filter: blur(10px) saturate(1.1);
}
@media (max-width: 900px) {
  .topbar {
    margin-left: -14px;
    margin-right: -14px;
    padding: 16px 14px 10px;
  }
}

/* 2) 壁纸层：放到内容之下（负层级），避免盖住文字 */
.wallpaper {
  z-index: -1;
  background-image: url('/gf/admin/wallpaper.jpg?v=20261122'); /* 兜底，运行时内联样式会覆盖 */
  opacity: 1;
}
.shell { isolation: isolate; }

/* 3) 遮罩再轻一点，且只在文字附近压暗 */
.wallpaper::after {
  background:
    linear-gradient(180deg, rgba(5, 10, 20, .04) 0%, rgba(5, 10, 20, .12) 60%, rgba(5, 10, 20, .34) 100%),
    linear-gradient(90deg, rgba(5, 10, 20, .30) 0%, rgba(5, 10, 20, 0) 40%, rgba(5, 10, 20, .05) 100%);
}

/* ═══ 全屏物理泡泡画布 ═══ */
.bubble-canvas {
  position: fixed; inset: 0;
  width: 100%; height: 100%;
  z-index: -1;              /* 在壁纸之上、内容之下 */
  pointer-events: none;
  display: block;
}
.definition-preview {
  margin-top: 8px; max-height: 320px; overflow: auto; white-space: pre-wrap;
  background: rgba(0, 0, 0, .28); border: 1px solid var(--border-soft);
  border-radius: 6px; padding: 12px; font-size: 12px; line-height: 1.6;
}

/* ═══════════════ 三端适配：PC / 平板 / 手机 ═══════════════ */

/* ---------- 平板（769–1023）：侧栏收成图标轨 ---------- */
@media (max-width: 1023px) and (min-width: 769px) {
  .side { width: 76px; padding: 16px 8px; align-items: center; gap: 14px; }
  .brand { justify-content: center; }
  .brand-text { display: none; }
  .side nav { width: 100%; }
  .side nav button { justify-content: center; gap: 0; padding: 10px 0; }
  .side nav button span { display: none; }
  .side nav button.active::before { left: -8px; }
  .who { display: none; }
  .main { padding: 0 20px 32px; }
  .cards { grid-template-columns: repeat(auto-fit, minmax(150px, 1fr)); }
  .grid { grid-template-columns: repeat(auto-fit, minmax(180px, 1fr)); }
  .split { grid-template-columns: 1fr; }
  .topbar h1 { font-size: 17px; }
}

/* ---------- 手机（≤768）：顶部横向导航 + 单列 ---------- */
@media (max-width: 768px) {
  .shell { flex-direction: column; }
  .side {
    width: 100%; flex-direction: row; align-items: center; gap: 8px;
    padding: 8px 10px; border-right: 0; border-bottom: 1px solid var(--border-soft);
    box-shadow: none; position: sticky; top: 0; z-index: 40;
    background: linear-gradient(180deg, #060c16 0%, #0a1526 100%);
  }
  .brand { display: flex; flex: 0 0 auto; }
  .brand-text { display: none; }
  .side nav {
    flex-direction: row; gap: 2px; overflow-x: auto; flex: 1;
    -webkit-overflow-scrolling: touch; scrollbar-width: none;
  }
  .side nav::-webkit-scrollbar { display: none; }
  .side nav button { padding: 8px 10px; gap: 6px; white-space: nowrap; }
  .side nav button span { display: none; }
  .side nav button.active::before { display: none; }
  .who { display: none; }

  .main { padding: 0 12px 28px; }
  .topbar { padding: 10px 0; flex-wrap: wrap; gap: 8px; }
  .topbar h1 { font-size: 16px; }
  .topbar-actions { width: 100%; justify-content: flex-end; }

  .cards { grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 10px; }
  .grid { grid-template-columns: 1fr; }
  .split { grid-template-columns: 1fr; }
  .card { padding: 12px; }
  .row { flex-wrap: wrap; }
  h3 { font-size: 13px; }

  table { display: block; overflow-x: auto; white-space: nowrap; -webkit-overflow-scrolling: touch; }
  button, input, select, textarea { font-size: 14px; min-height: 40px; }
  button.mini, .mini { min-height: 32px; }
  .definition-preview { max-height: 240px; font-size: 11px; }
  .bubble-canvas { opacity: .55; }
}

/* ---------- 小屏（≤420）：单列 ---------- */
@media (max-width: 420px) {
  .cards { grid-template-columns: 1fr; }
  .main { padding: 0 10px 24px; }
  .topbar h1 { font-size: 15px; }
}

/* ---------- 触屏：去掉 hover 位移，扩大点按区域 ---------- */
@media (hover: none) {
  .card:hover, .list li:hover, button:hover { transform: none; }
  button { min-height: 40px; }
}
/* ---------- 手机端细节修正：标题内移 / 刷新钮 / 导航滚动 ---------- */
@media (max-width: 768px) {
  .main { padding: 0 18px 30px; }

  /* 标题整体往里，拉开与屏幕边缘的距离 */
  .topbar {
    flex-direction: column; align-items: stretch; gap: 2px;
    padding: 10px 2px 10px;
  }
  /* 整体右移：用 margin 带动 ✦ 装饰与标题下划线一起移动 */
  .topbar h1 { font-size: 20px; padding-left: 26px; margin-left: 26px; }
  .topbar-actions {
    width: 100%; justify-content: space-between; padding: 0 2px;
  }
  .topbar-actions .sub { font-size: 11px; opacity: .75; }
  .topbar-actions button { margin-right: 2px; }

  /* 顶部滑动栏：右侧留出呼吸空间 + 渐隐提示可滑动 */
  .side { padding: 8px 8px 8px 10px; }
  .side nav {
    padding-right: 20px;
    mask-image: linear-gradient(to right, #000 88%, transparent 100%);
    -webkit-mask-image: linear-gradient(to right, #000 88%, transparent 100%);
  }
  .side nav button { flex: 0 0 auto; }
}
/* ---------- 手机端去掉导航栏里的金色 ✦ 分隔装饰 ---------- */
@media (max-width: 768px) {
  .ornament { display: none; }
  .side { gap: 6px; }
}</style>





