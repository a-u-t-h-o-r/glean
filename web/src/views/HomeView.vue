<script setup lang="ts">
import { computed, nextTick, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import MarkdownView from '@/components/MarkdownView.vue'
import AnswerIndexCard from '@/components/AnswerIndexCard.vue'
import MessagePageCard from '@/components/MessagePageCard.vue'
import { streamMessage } from '@/api/questions'
import { createSession, listMessages, listSessions, type SessionSummary } from '@/api/sessions'
import { ApiError } from '@/api/request'
import type { SessionMessage } from '@/api/types'
import { COPY } from '@/utils/copy'

/**
 * 首页会话（B58 / B59 / B63 / B64 / B65 / B66）。
 *
 * 数据全部来自服务端，没有一处本地伪造：
 * - 建会话：`POST /api/sessions {mode:'CHAT'}`（api-spec §5.4，只有闲聊才用这个端点）；
 * - 发消息：`POST /api/sessions/{id}/messages` 真 SSE（§5.3），逐帧渲染，不做打字机；
 * - 历史：`GET /api/sessions/{id}/messages`，刷新后原样回来；
 * - 会话列表：`GET /api/sessions`。
 *
 * 拆题结果要进会话就靠 `message.pageId`（契约 §5.3 v1.33 已下发）：工作台「就这页提问」会把
 * `?pageId=` 带到这里，发送时随消息一起提交，助手气泡下方由 `MessagePageCard` 渲染这一页的题。
 * 不带 `pageId` 时不做任何假装——没有卡片位，也不编造拆题结果。
 */

const TEXT_LIMIT = 4000

const router = useRouter()
const route = useRoute()

const sessions = ref<SessionSummary[]>([])
const sessionsLoading = ref(false)
const sessionsError = ref(false)

const activeSessionId = ref<number | null>(null)
const messages = ref<SessionMessage[]>([])
const messagesLoading = ref(false)

/**
 * 从工作台「就这页提问」跳过来时带的页（B92）：挂到这条消息上，
 * 后端会把 USER 与 ASSISTANT 两行的 page_id 写成同值（契约 §5.3 v1.33）。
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
const canSend = computed(
  () => draft.value.trim().length > 0 && !draftTooLong.value && !sending.value,
)

const hasMessages = computed(() => messages.value.length > 0)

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
}

async function reloadMessages(sessionId: number): Promise<void> {
  try {
    const page = await listMessages(sessionId, { size: 100 })
    messages.value = page.items
  } catch {
    // 拉历史失败不影响刚流完的内容，保留现有渲染
  }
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
  draft.value = ''
}

async function send(): Promise<void> {
  const content = draft.value.trim()
  if (!content || draftTooLong.value || sending.value) return

  sending.value = true
  sendError.value = null
  clarifyText.value = null
  streamText.value = ''
  draft.value = ''

  try {
    if (activeSessionId.value === null) {
      const created = await createSession({ mode: 'CHAT' })
      activeSessionId.value = created.id
      messages.value = []
    }
    const sessionId = activeSessionId.value

    abort = new AbortController()
    await streamMessage(
      sessionId,
      attachedPageId.value === null ? { content } : { content, pageId: attachedPageId.value },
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

function goWorkbench(): void {
  void router.push('/workbench')
}

onMounted(async () => {
  await loadSessions()
  const first = sessions.value[0]
  if (first) await openSession(first.id)
})
</script>

<template>
  <div class="home">
    <header class="home__head">
      <h1 class="home__title">{{ COPY.home.title }}</h1>
      <p class="home__intro">{{ COPY.home.chatIntro }}</p>
    </header>

    <div class="home__layout">
      <section class="home__main glean-card">
        <div ref="streamBox" v-loading="messagesLoading" class="home__stream">
          <el-empty
            v-if="!hasMessages && !messagesLoading && !streamText && !sending"
            :description="COPY.home.chatEmpty"
          />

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
              <!-- B92：挂页的消息在正文下方渲染题目卡；没有 pageId 就完全不占位 -->
              <MessagePageCard v-if="item.pageId" :page-id="item.pageId" />
            </template>
            <p v-else class="bubble__text">{{ item.contentMd }}</p>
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

        <div class="home__composer">
          <!-- 挂页提示：从工作台带过来时只有这一条消息会挂页，发完自动摘掉 -->
          <div v-if="attachedPageId !== null" class="home__attach">
            <el-tag type="info" effect="plain" size="small">{{ COPY.home.chatPageAttach }}</el-tag>
            <span class="home__attach-id">#{{ attachedPageId }}</span>
            <el-button text size="small" @click="detachPage">{{ COPY.home.chatPageDetach }}</el-button>
          </div>
          <el-input
            v-model="draft"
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
              <el-button text type="primary" @click="goWorkbench">{{ COPY.home.chatImageEntry }}</el-button>
              <span class="home__hint">{{ COPY.home.chatImageHint }}</span>
            </div>
            <div class="home__composer-right">
              <el-button v-if="sending" @click="stop">{{ COPY.home.streamStopped }}</el-button>
              <el-button type="primary" :loading="sending" :disabled="!canSend" @click="send">
                {{ sending ? COPY.home.chatSending : COPY.home.chatSend }}
              </el-button>
            </div>
          </div>
          <p v-if="draftTooLong" class="home__error">{{ COPY.home.textTooLong }}</p>
        </div>
      </section>

      <aside class="home__side glean-card">
        <header class="home__side-head">
          <h2 class="home__side-title">{{ COPY.home.chatSessionsTitle }}</h2>
          <el-button text type="primary" size="small" @click="startNewSession">
            {{ COPY.home.chatNewSession }}
          </el-button>
        </header>

        <p v-if="sessionsError" class="home__side-empty">{{ COPY.home.recentFailed }}</p>
        <p v-else-if="!sessionsLoading && sessions.length === 0" class="home__side-empty">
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
      </aside>
    </div>
  </div>
</template>

<style scoped>
.home {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.home__title {
  margin: 0;
  font-size: 22px;
  font-weight: 600;
}

.home__intro {
  margin: 6px 0 0;
  color: var(--el-text-color-secondary);
  font-size: 13px;
}

.home__layout {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 260px;
  gap: 16px;
  align-items: start;
}

.home__main {
  display: flex;
  flex-direction: column;
  min-height: 520px;
  padding: 0;
}

.home__stream {
  flex: 1;
  min-height: 320px;
  max-height: 60vh;
  overflow-y: auto;
  padding: 16px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.bubble {
  border-radius: 10px;
  padding: 10px 12px;
  max-width: 88%;
}

.bubble--user {
  align-self: flex-end;
  background: var(--el-color-primary-light-9);
}

.bubble--assistant {
  align-self: flex-start;
  background: var(--el-fill-color-light);
}

.bubble__who {
  margin: 0 0 4px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.bubble__text {
  margin: 0;
  white-space: pre-wrap;
  word-break: break-word;
}

.bubble__thinking {
  margin: 0;
  color: var(--el-text-color-secondary);
  font-size: 13px;
}

.home__notice {
  margin: 4px 0;
}

.home__attach {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
}

.home__attach-id {
  font-size: 12px;
  color: var(--glean-text-muted);
  font-variant-numeric: tabular-nums;
}

.home__composer {
  border-top: 1px solid var(--el-border-color-lighter);
  padding: 12px 16px 14px;
}

.home__composer-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 8px;
  flex-wrap: wrap;
}

.home__composer-left,
.home__composer-right {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.home__hint {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.home__error {
  margin: 6px 0 0;
  font-size: 12px;
  color: var(--el-color-danger);
}

.home__side {
  padding: 14px;
}

.home__side-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 8px;
}

.home__side-title {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
}

.home__side-empty {
  margin: 0;
  font-size: 13px;
  color: var(--el-text-color-secondary);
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
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 8px 10px;
  border: none;
  border-radius: 8px;
  background: transparent;
  cursor: pointer;
  text-align: left;
  font-size: 13px;
  color: var(--el-text-color-primary);
}

.session-list__item:hover {
  background: var(--el-fill-color-light);
}

.session-list__item--active {
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
}

.session-list__title {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.session-list__meta {
  flex: 0 0 auto;
  color: var(--el-text-color-secondary);
  font-variant-numeric: tabular-nums;
}

@media (max-width: 1023px) {
  .home__layout {
    grid-template-columns: minmax(0, 1fr);
  }

  .home__side {
    order: -1;
  }
}
</style>
