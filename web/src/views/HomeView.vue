<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import MarkdownView from '@/components/MarkdownView.vue'
import AnswerIndexCard from '@/components/AnswerIndexCard.vue'
import MessagePageCard from '@/components/MessagePageCard.vue'
import { listQuestions, streamMessage } from '@/api/questions'
import { createPage } from '@/api/pages'
import { newIdempotencyKey } from '@/api/request'
import { useSolveQueue } from '@/composables/useSolveQueue'
import { looksLikeProblem } from '@/utils/problem-detect'
import { createSession, listMessages, listSessions, type SessionSummary } from '@/api/sessions'
import { ApiError } from '@/api/request'
import type { SessionMessage } from '@/api/types'
import { useUploadStore } from '@/stores/upload'
import { COPY } from '@/utils/copy'

/**
 * 首页 = 唯一主界面（033 D-2′ §7.1：工作台并入对话）。
 *
 * 数据全部来自服务端，没有一处本地伪造：
 * - 建会话：`POST /api/sessions {mode:'CHAT'}`（api-spec §5.4，只有闲聊才用这个端点）；
 * - 发消息：`POST /api/sessions/{id}/messages` 真 SSE（§5.3），逐帧渲染，不做打字机；
 * - 历史：`GET /api/sessions/{id}/messages`，刷新后原样回来；
 * - 会话列表：`GET /api/sessions`。
 *
 * 拆题能力（原工作台）搬进 composer：选图 / 拍照 / 贴题都走 `POST /api/pages` 建页，
 * 建好后把 pageId 挂到**下一条**消息上（契约 §5.3 v1.33 双写），助手气泡下方由
 * `MessagePageCard` 渲染这一页的题。没建页的纯聊天不会产生任何 `POST /api/pages`。
 */

const TEXT_LIMIT = 4000

const router = useRouter()
const route = useRoute()
const upload = useUploadStore()

const sessions = ref<SessionSummary[]>([])
const sessionsLoading = ref(false)
const sessionsError = ref(false)

const activeSessionId = ref<number | null>(null)
const messages = ref<SessionMessage[]>([])
const messagesLoading = ref(false)

/**
 * 待挂页（B92 / D-2′）：`?pageId=` 带进来，或由 composer 里刚建好的页写入。
 * 发送时随消息提交，发完即摘掉——不让后面每条消息都挂同一页。
 */
const attachedPageId = ref<number | null>(readPageIdFromQuery())

function readPageIdFromQuery(): number | null {
  const raw = route.query.pageId
  const value = Array.isArray(raw) ? raw[0] : raw
  const parsed = Number(value)
  return Number.isFinite(parsed) && parsed > 0 ? parsed : null
}
const draft = ref('')
const sending = ref(false)
const streamText = ref('')
const sendError = ref<string | null>(null)
const clarifyText = ref<string | null>(null)

const streamBox = ref<HTMLElement | null>(null)

let abort: AbortController | null = null

const draftLength = computed(() => draft.value.length)
const draftTooLong = computed(() => draftLength.value > TEXT_LIMIT)
// B98（035 §5.1）：贴图/贴题拆完之后不写字也要能发 —— 有挂页就够了
const canSend = computed(
  () => (draft.value.trim().length > 0 || attachedPageId.value !== null) && !draftTooLong.value && !sending.value,
)

const hasMessages = computed(() => messages.value.length > 0)

/* ---------------- composer 里的拆题入口（原工作台能力） ---------------- */

const fileInput = ref<HTMLInputElement | null>(null)
const cameraInput = ref<HTMLInputElement | null>(null)
const textOpen = ref(false)
const textDraft = ref('')

const textLength = computed(() => textDraft.value.length)
const textTooLong = computed(() => textLength.value > TEXT_LIMIT)
const textCanSubmit = computed(
  () => textDraft.value.trim().length > 0 && !textTooLong.value && !upload.busy,
)

/** 建页中：三个入口都禁用，但不锁整个页面（9004 退避只禁上传按钮，§7.9） */
const canAttach = computed(() => !upload.busy && !sending.value)
const attachError = computed(() => {
  const error = upload.error
  return error ? `${error.message}（${error.code}）` : null
})

function pickImage(): void {
  fileInput.value?.click()
}

function takePhoto(): void {
  cameraInput.value?.click()
}

async function onFilePicked(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  await attachImage(file, input === cameraInput.value ? 'CAPTURE' : 'UPLOAD')
}

/** 建页成功后把 pageId 挂到下一条消息上 */
async function attachImage(file: File, source: 'UPLOAD' | 'CAPTURE'): Promise<void> {
  if (!canAttach.value) return
  await upload.start(file, source)
  syncAttachedPage()
}

function syncAttachedPage(): void {
  const pageId = upload.page?.pageId
  if (!pageId) return
  attachedPageId.value = pageId
  ElMessage.success(COPY.home.attachReady)
}

function openTextDialog(): void {
  if (!canAttach.value) return
  textOpen.value = true
}

async function submitText(): Promise<void> {
  const text = textDraft.value.trim()
  if (!text || textTooLong.value) return
  await upload.startText(text)
  if (upload.page) {
    syncAttachedPage()
    textOpen.value = false
    textDraft.value = ''
  }
}

/** 截图直接粘进来（原工作台 onPaste 的行为） */
function onPaste(event: ClipboardEvent): void {
  const items = event.clipboardData?.items
  if (!items || !canAttach.value) return
  for (const item of items) {
    if (item.kind === 'file' && item.type.startsWith('image/')) {
      const file = item.getAsFile()
      if (file) {
        event.preventDefault()
        void attachImage(file, 'UPLOAD')
        return
      }
    }
  }
}

function onDrop(event: DragEvent): void {
  const file = event.dataTransfer?.files?.[0]
  if (!file || !file.type.startsWith('image/')) return
  event.preventDefault()
  void attachImage(file, 'UPLOAD')
}

function onDragOver(event: DragEvent): void {
  if (event.dataTransfer?.types.includes('Files')) event.preventDefault()
}

/* ---------------- 会话 ---------------- */

function messageOf(cause: unknown): string {
  if (cause instanceof ApiError) return `${cause.message}（${cause.code}）`
  if (cause instanceof Error) return cause.message
  return COPY.home.chatFailed
}

function titleOf(session: SessionSummary): string {
  return session.title?.trim() || COPY.home.chatTitle
}

async function loadSessions(): Promise<void> {
  sessionsLoading.value = true
  sessionsError.value = false
  try {
    const page = await listSessions({ page: 1, size: 10, mode: 'CHAT' })
    sessions.value = page.items
  } catch {
    sessionsError.value = true
  } finally {
    sessionsLoading.value = false
  }
}

async function openSession(sessionId: number): Promise<void> {
  // 会话 id 落在 URL 上（replace，不新增历史），这样从题目详情返回或刷新都能回到同一段对话
  syncSessionQuery(sessionId)
  if (activeSessionId.value === sessionId) return
  activeSessionId.value = sessionId
  sendError.value = null
  clarifyText.value = null
  streamText.value = ''
  messagesLoading.value = true
  try {
    const page = await listMessages(sessionId, { size: 100 })
    messages.value = page.items
  } catch {
    messages.value = []
  } finally {
    messagesLoading.value = false
  }
  await scrollToBottom()
}

async function reloadMessages(sessionId: number): Promise<void> {
  try {
    const page = await listMessages(sessionId, { size: 100 })
    messages.value = page.items
  } catch {
    // 拉历史失败不影响刚流完的内容，保留现有渲染
  }
}

/** 只改 session 这个查询参数，其余（比如 pageId）保持原样 */
function syncSessionQuery(sessionId: number | null): void {
  const query = { ...route.query }
  if (sessionId === null) delete query.session
  else query.session = String(sessionId)
  void router.replace({ query })
}

async function scrollToBottom(): Promise<void> {
  await nextTick()
  const box = streamBox.value
  if (box) box.scrollTop = box.scrollHeight
}

async function startNewSession(): Promise<void> {
  abort?.abort()
  abort = null
  sending.value = false
  streamText.value = ''
  sendError.value = null
  clarifyText.value = null
  messages.value = []
  activeSessionId.value = null
  syncSessionQuery(null)
  draft.value = ''
}

const AUTO_ROUTED_KEY = 'glean.autoRoutedPages'

function readAutoRouted(): Record<string, string> {
  try {
    const raw = sessionStorage.getItem(AUTO_ROUTED_KEY)
    return raw ? (JSON.parse(raw) as Record<string, string>) : {}
  } catch {
    return {}
  }
}

/**
 * A136（036 §2）：判定「像不像一道题」——像题就「建页 → 空 content + pageId」，
 * 不像题就是普通闲聊直答。阈值与误判成本写在 utils/problem-detect.ts 的注释里。
 *
 * 这里存 pageId → 原始草稿：气泡上的「改成直接聊天回答」要靠它把原话重发一次；
 * 放 sessionStorage 是为了刷新后按钮仍然可用（不落库、不上传）。
 */
const autoRouted = ref<Record<string, string>>(readAutoRouted())

function markAutoRouted(pageId: number, text: string): void {
  autoRouted.value = { ...autoRouted.value, [String(pageId)]: text }
  try {
    sessionStorage.setItem(AUTO_ROUTED_KEY, JSON.stringify(autoRouted.value))
  } catch {
    // 隐私模式下 sessionStorage 可能不可写：内存里的值够用，不阻断发送
  }
}

function autoRouteText(pageId: number | null | undefined): string | null {
  if (pageId === null || pageId === undefined) return null
  return autoRouted.value[String(pageId)] ?? null
}

/** 卡片刷新令牌：每解完一题递增一次，MessagePageCard 据此绕缓存重拉 */
const pageRefresh = ref<Record<number, number>>({})

function bumpPage(pageId: number): void {
  pageRefresh.value = { ...pageRefresh.value, [pageId]: (pageRefresh.value[pageId] ?? 0) + 1 }
}

/**
 * B98（035 §5）：消息 done 之后把这一页还没解的题串行跑完。
 * 复用 useSolveQueue（并发 1 / 3003 退避 / 跳过 invalid 都在里面），
 * 但**不渲染 delta**——所有者要的是答案那一行，不是再看一遍推导。
 */
async function autoSolvePage(pageId: number): Promise<void> {
  try {
    const result = await listQuestions({ pageId, page: 1, size: 20 })
    const queue = useSolveQueue()
    queue.load(result.items)
    const todo = queue.items.value.filter((item) => item.state === 'pending' || item.state === 'failed')
    if (todo.length === 0) {
      bumpPage(pageId)
      return
    }
    // 逐题落定时刷新卡片状态（轮询状态串，不依赖 delta）
    const snapshot = (): string => queue.items.value.map((item) => item.questionId + ':' + item.state).join(',')
    let last = snapshot()
    const timer = window.setInterval(() => {
      const next = snapshot()
      if (next !== last) {
        last = next
        bumpPage(pageId)
      }
    }, 800)
    try {
      await queue.run()
    } finally {
      window.clearInterval(timer)
      bumpPage(pageId)
    }
  } catch {
    // 自动解答失败不影响消息本身：卡片上会显示失败态与「重试」
  }
}

/** 只重跑某一题（035 §5 判据 5） */
async function retryOneQuestion(pageId: number | null | undefined, questionId: number): Promise<void> {
  if (pageId === null || pageId === undefined) return
  try {
    const result = await listQuestions({ pageId, page: 1, size: 20 })
    const target = result.items.filter((item) => item.id === questionId)
    if (target.length === 0) return
    const queue = useSolveQueue()
    queue.load(target)
    await queue.run()
  } catch {
    // 失败态由卡片显示，这里不再叠加提示
  } finally {
    bumpPage(pageId)
  }
}

/** 误判兜底：把这段文字改发成普通聊天消息（不再建页，也不回收已建的页） */
function routeAsChat(pageId: number | null | undefined): void {
  const text = autoRouteText(pageId)
  if (!text) return
  void dispatch(text, true)
}

async function send(): Promise<void> {
  await dispatch(draft.value, false)
}

async function dispatch(rawText: string, forceChat: boolean): Promise<void> {
  const content = rawText.trim()
  // 判据：有字或有挂页就能发（B98）；两者都没有直接退出
  if ((content.length === 0 && attachedPageId.value === null) || draftTooLong.value || sending.value) return

  sending.value = true
  sendError.value = null
  clarifyText.value = null
  streamText.value = ''
  draft.value = ''

  let sentPageId: number | null = null

  try {
    if (activeSessionId.value === null) {
      const created = await createSession({ mode: 'CHAT' })
      activeSessionId.value = created.id
      syncSessionQuery(created.id)
      messages.value = []
    }
    const sessionId = activeSessionId.value

    let pageId = attachedPageId.value
    let autoRoutedNow = false
    // A136：判定像题就先建页（纯文本、PASTE），再用「空 content + pageId」发消息（A133 语义）
    if (pageId === null && !forceChat && looksLikeProblem(content)) {
      const page = await createPage({ text: content }, newIdempotencyKey())
      pageId = page.pageId
      autoRoutedNow = true
      markAutoRouted(pageId, content)
    }
    sentPageId = pageId

    const body =
      pageId === null
        ? { content }
        : autoRoutedNow
          ? { content: '', pageId }
          : { content, pageId }

    abort = new AbortController()
    await streamMessage(
      sessionId,
      body,
      {
        onDelta: (payload) => {
          streamText.value += payload.text ?? ''
          void scrollToBottom()
        },
        onNeedClarify: (payload) => {
          clarifyText.value = payload.question?.trim() || COPY.home.chatClarify
        },
        onDone: () => {
          streamText.value = ''
        },
      },
      { signal: abort.signal },
    )
  } catch (cause) {
    sendError.value = messageOf(cause)
  } finally {
    abort = null
    sending.value = false
    // 挂页只对这一次发送有效；发完就摘掉，避免后面每条消息都挂着同一页
    attachedPageId.value = null
    if (route.query.pageId !== undefined) {
      const next = { ...route.query }
      delete next.pageId
      void router.replace({ query: next })
    }
    if (activeSessionId.value !== null) {
      await reloadMessages(activeSessionId.value)
      await loadSessions()
      await scrollToBottom()
    }
    // 消息落定后开始自动解答（带 pageId 才有意义）
    if (sentPageId !== null) void autoSolvePage(sentPageId)
  }
}

function detachPage(): void {
  attachedPageId.value = null
  if (route.query.pageId !== undefined) {
    const next = { ...route.query }
    delete next.pageId
    void router.replace({ query: next })
  }
}

function stop(): void {
  abort?.abort()
  abort = null
  sending.value = false
  ElMessage.info(COPY.home.streamStopped)
  if (activeSessionId.value !== null) void reloadMessages(activeSessionId.value)
}

function onKeydown(event: KeyboardEvent): void {
  if (event.key !== 'Enter' || event.shiftKey) return
  event.preventDefault()
  void send()
}

function refresh(): void {
  void loadSessions()
}

onMounted(async () => {
  window.addEventListener('paste', onPaste)
  await loadSessions()
  const fromQuery = Number(route.query.session)
  if (Number.isFinite(fromQuery) && fromQuery > 0) await openSession(fromQuery)
  // D-2′ 留白型首页：进来就是空的 composer + 最近会话列表，
  // 不自动打开最近一条（否则首屏被上一轮的长答案占满，且 composer 上方的挂页提示会跟着变）
})

onBeforeUnmount(() => {
  window.removeEventListener('paste', onPaste)
  abort?.abort()
  abort = null
})
</script>

<template>
  <div class="home">
    <header class="home__head">
      <h1 class="home__title" tabindex="-1">{{ COPY.home.title }}</h1>
      <p class="home__intro">{{ COPY.home.chatIntro }}</p>
    </header>

    <section v-if="hasMessages || sending || messagesLoading" class="home__stream-card glean-card">
      <div ref="streamBox" v-loading="messagesLoading" class="home__stream">
        <article
          v-for="item in messages"
          :key="item.id"
          class="bubble"
          :class="`bubble--${item.role.toLowerCase()}`"
        >
          <p class="bubble__who">
            {{ item.role === 'USER' ? COPY.home.chatYou : COPY.home.chatAssistant }}
          </p>
          <template v-if="item.role === 'ASSISTANT'">
            <!-- A136：判定像题后自动建页解答，气泡上方明示 + 给误判兜底 -->
            <div v-if="autoRouteText(item.pageId)" class="bubble__auto-route">
              <span>{{ COPY.home.autoRoutePrefix }} {{ item.pageId }} {{ COPY.home.autoRouteSuffix }}</span>
              <el-button
                link
                type="primary"
                size="small"
                class="bubble__auto-route-fallback"
                @click="routeAsChat(item.pageId)"
              >
                {{ COPY.home.autoRouteFallback }}
              </el-button>
            </div>
            <AnswerIndexCard
              v-if="item.status !== 'streaming'"
              :source="item.contentMd ?? ''"
              :section-key="item.id"
            />
            <MarkdownView
              :source="item.contentMd ?? ''"
              :streaming="item.status === 'streaming'"
              :section-key="item.id"
            />
            <!-- 挂页的消息在正文下方渲染题目卡；没有 pageId 就完全不占位 -->
            <MessagePageCard
              v-if="item.pageId"
              :page-id="item.pageId"
              :refresh-key="pageRefresh[item.pageId] ?? 0"
              @retry="(questionId) => retryOneQuestion(item.pageId, questionId)"
            />
          </template>
          <p v-else class="bubble__text">
            {{ item.contentMd || autoRouteText(item.pageId) || COPY.home.emptyUserContent }}
          </p>
        </article>

        <article v-if="sending" class="bubble bubble--assistant">
          <p class="bubble__who">{{ COPY.home.chatAssistant }}</p>
          <p v-if="!streamText" class="bubble__thinking">{{ COPY.home.chatThinking }}</p>
          <MarkdownView v-else :source="streamText" streaming />
        </article>

        <el-alert
          v-if="clarifyText"
          class="home__notice"
          type="warning"
          :closable="false"
          show-icon
          :title="COPY.home.chatClarify"
          :description="clarifyText"
        />
        <el-alert
          v-if="sendError"
          class="home__notice"
          type="error"
          :closable="false"
          show-icon
          :title="COPY.home.chatFailed"
          :description="sendError"
        />
      </div>
    </section>

    <section
      class="home__composer glean-card"
      @drop="onDrop"
      @dragover="onDragOver"
    >
      <!-- 待挂页：来自 ?pageId= 或刚在家里的 composer 上建好的页 -->
      <div v-if="attachedPageId !== null" class="home__attach">
        <el-tag type="info" effect="plain" size="small">{{ COPY.home.chatPageAttach }}</el-tag>
        <span class="home__attach-id">#{{ attachedPageId }}</span>
        <el-button text size="small" @click="detachPage">{{ COPY.home.chatPageDetach }}</el-button>
      </div>

      <el-input
        v-model="draft"
        class="home__input"
        type="textarea"
        :rows="3"
        :maxlength="TEXT_LIMIT"
        show-word-limit
        :placeholder="COPY.home.chatPlaceholder"
        :disabled="sending"
        @keydown="onKeydown"
      />

      <div class="home__composer-actions">
        <div class="home__composer-left">
          <el-button class="attach-image" size="small" :disabled="!canAttach" @click="pickImage">
            {{ COPY.home.attachImage }}
          </el-button>
          <el-button class="attach-camera" size="small" :disabled="!canAttach" @click="takePhoto">
            {{ COPY.home.attachCamera }}
          </el-button>
          <el-button
            class="attach-text"
            size="small"
            text
            type="primary"
            :disabled="!canAttach"
            @click="openTextDialog"
          >
            {{ COPY.home.attachText }}
          </el-button>
          <span v-if="upload.busy" class="home__hint">{{ COPY.home.attachUploading }}</span>
        </div>
        <div class="home__composer-right">
          <el-button v-if="sending" @click="stop">{{ COPY.home.streamStopped }}</el-button>
          <el-button type="primary" :loading="sending" :disabled="!canSend" @click="send">
            {{ sending ? COPY.home.chatSending : COPY.home.chatSend }}
          </el-button>
        </div>
      </div>

      <p v-if="draftTooLong" class="home__error">{{ COPY.home.textTooLong }}</p>
      <p v-if="attachError" class="home__error">{{ attachError }}</p>
    </section>

    <section class="home__recent">
      <header class="home__recent-head">
        <h2 class="home__recent-title">{{ COPY.home.chatSessionsTitle }}</h2>
        <el-button text type="primary" size="small" @click="startNewSession">
          {{ COPY.home.chatNewSession }}
        </el-button>
      </header>

      <p v-if="sessionsError" class="home__recent-empty">
        {{ COPY.home.recentFailed }}
        <el-button text type="primary" size="small" @click="refresh">
          {{ COPY.home.recentRetry }}
        </el-button>
      </p>
      <p v-else-if="!sessionsLoading && sessions.length === 0" class="home__recent-empty">
        {{ COPY.home.chatSessionsEmpty }}
      </p>

      <ul v-else class="session-list">
        <li v-for="item in sessions" :key="item.id">
          <button
            type="button"
            class="session-list__item"
            :class="{ 'session-list__item--active': item.id === activeSessionId }"
            @click="openSession(item.id)"
          >
            <span class="session-list__title">{{ titleOf(item) }}</span>
            <span class="session-list__meta">{{ item.messageCount }}</span>
          </button>
        </li>
      </ul>
    </section>

    <input
      ref="fileInput"
      class="home__file-input"
      type="file"
      accept="image/*"
      @change="onFilePicked"
    />
    <input
      ref="cameraInput"
      class="home__file-input"
      type="file"
      accept="image/*"
      capture="environment"
      @change="onFilePicked"
    />

    <el-dialog v-model="textOpen" :title="COPY.home.attachTextTitle" width="560px">
      <p class="home__dialog-hint">{{ COPY.home.attachTextHint }}</p>
      <el-input
        v-model="textDraft"
        class="attach-text__input"
        type="textarea"
        :rows="8"
        :maxlength="TEXT_LIMIT"
        show-word-limit
        :placeholder="COPY.home.attachTextPlaceholder"
      />
      <p class="home__dialog-counter">
        {{ COPY.home.textCountMid }}
      </p>
      <p v-if="textTooLong" class="home__error">{{ COPY.home.textTooLong }}</p>
      <p v-if="attachError" class="home__error">{{ attachError }}</p>
      <template #footer>
        <el-button @click="textOpen = false">{{ COPY.common.cancel }}</el-button>
        <el-button
          class="attach-text__submit"
          type="primary"
          :loading="upload.busy"
          :disabled="!textCanSubmit"
          @click="submitText"
        >
          {{ COPY.home.attachSubmit }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
/* 留白型首页（§7.1 第 5 条）：居中标题 + 居中 composer + 下方最近会话 */
.home {
  display: flex;
  flex-direction: column;
  gap: 20px;
  /* 对话区宽度（agent-todos-038 §4）：1200px 居中，composer 与消息列表同宽。
     父容器 `.app-main` 自带 24px 左右内边距（1440 下内容区只有 1152），
     只写 max-width 会被父容器卡住到不了 1200，所以用 translate 居中到内容区中心、
     并让宽度按视口算，再退回 1279 以下占满。 */
  width: 1200px;
  max-width: 1200px;
  position: relative;
  left: 50%;
  transform: translateX(-50%);
  padding: 24px 12px 40px;
}

.home__head {
  text-align: center;
  padding-top: 24px;
}

.home__title {
  margin: 0 0 8px;
  font-size: 26px;
  font-weight: 600;
}

.home__intro {
  margin: 0;
  color: var(--glean-text-secondary);
  font-size: 13px;
}

.home__stream-card,
.home__composer {
  padding: 12px 16px;
}

.home__stream {
  display: flex;
  flex-direction: column;
  gap: 12px;
  max-height: 52vh;
  overflow-y: auto;
}

.bubble {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
}

.bubble__who {
  margin: 0;
  font-size: 12px;
  color: var(--glean-text-muted);
}

.bubble--user {
  align-items: flex-end;
}

.bubble--user .bubble__text {
  margin: 0;
  padding: 8px 12px;
  border-radius: var(--glean-radius-sm);
  background: var(--glean-accent-soft, #eef2ff);
  white-space: pre-wrap;
  word-break: break-word;
}

.bubble--assistant {
  align-items: stretch;
}

.bubble__thinking {
  margin: 0;
  color: var(--glean-text-muted);
  font-size: 13px;
}

.home__attach {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}

.home__attach-id {
  font-size: 12px;
  color: var(--glean-text-muted);
  font-variant-numeric: tabular-nums;
}

.home__composer-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 8px;
}

.home__composer-left {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  min-width: 0;
}

.home__composer-right {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 8px;
}

.home__hint {
  font-size: 12px;
  color: var(--glean-text-muted);
}

.home__error {
  margin: 6px 0 0;
  font-size: 12px;
  color: var(--el-color-danger);
}

.home__notice {
  margin-top: 4px;
}

.home__recent {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.home__recent-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.home__recent-title {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
  color: var(--glean-text-secondary);
}

.home__recent-empty {
  margin: 0;
  font-size: 13px;
  color: var(--glean-text-muted);
}

.session-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.session-list__item {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  padding: 8px 10px;
  border: 1px solid transparent;
  border-radius: var(--glean-radius-sm);
  background: var(--glean-surface);
  color: var(--glean-text);
  font-size: 13px;
  text-align: left;
  cursor: pointer;
}

.session-list__item:hover {
  border-color: var(--glean-border);
}

.session-list__item--active {
  border-color: var(--glean-accent);
  background: var(--glean-accent-soft, #eef2ff);
}

.session-list__title {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.session-list__meta {
  color: var(--glean-text-muted);
  font-variant-numeric: tabular-nums;
}

.home__file-input {
  display: none;
}

.home__dialog-hint {
  margin: 0 0 8px;
  font-size: 12px;
  color: var(--glean-text-muted);
}

.home__dialog-counter {
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--glean-text-muted);
  text-align: right;
}

@media (max-width: 1279px) {
  .home {
    /* 1024–1279 之间不保留两侧留白（agent-todos-038 §4）：
       抵掉 .app-main 的水平内边距（24px，≤767 时是 16px） */
    width: calc(100% + var(--glean-page-pad) * 2);
    max-width: none;
    position: static;
    left: auto;
    transform: none;
    margin-inline: calc(var(--glean-page-pad) * -1);
    padding: 16px 0 24px;
  }

  .home__title {
    font-size: 22px;
  }

  .home__composer-actions {
    flex-wrap: wrap;
  }

  .home__composer-right {
    margin-left: 0;
    width: 100%;
    justify-content: flex-end;
  }
}
</style>
