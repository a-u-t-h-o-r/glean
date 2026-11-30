/**
 * 契约类型：逐字转写 docs/api-spec.md v1.1（§3 数据字典 / §4 枚举 / §5 端点响应）。
 * 规则（frontend-guide §7）：禁止 enum，一律联合字面量；命名与契约逐字一致；
 * 时间统一 string；服务端可空字段写 T | null，不用可选 ?；分页只用 Paged<T>。
 */

/* ===== §4.1 枚举（两端必须逐字一致） ===== */

/**
 * 实体上的学科码：来自运行时词表（api-spec v1.29 §5.9 `GET /api/meta/subjects`）。
 *
 * v1.33 §5.9：`/meta/enums` 的 subject 也必须由词表生成，所以前端**不再保留任何
 * 封闭联合类型**——词表加一项时不该出现「编译不过」或「下拉里没有」这类事。
 */
export type SubjectCode = string
export type PageStatus = 'parsed' | 'needs_review'
export type PageSource = 'PASTE' | 'UPLOAD' | 'CAPTURE'
/** api-spec v1.16 §4.1：`invalid` = 题面经复核确认不足，本题作废（不生成沉淀） */
export type SolveState = 'pending' | 'running' | 'done' | 'skipped' | 'failed' | 'invalid'
export type QuestionSource = 'AUTO_SPLIT' | 'MANUAL_CROP' | 'MANUAL_SPLIT'
export type SessionMode = 'SOLVE' | 'FOLLOWUP' | 'CHAT'
export type MessageRole = 'USER' | 'ASSISTANT' | 'SYSTEM'
export type MessageStatus = 'streaming' | 'done' | 'failed' | 'clarify'
export type Intent = 'NEW_SOLVE' | 'FOLLOWUP' | 'REVIEW' | 'CHAT'
export type SedimentStatus = 'draft' | 'pending' | 'confirmed'
export type ErrorCauseSource = 'SYSTEM_GUESS' | 'USER_EDIT'
export type Mastery = 0 | 1 | 2 | 3
export type ReviewResult = 'AGAIN' | 'HARD' | 'GOOD' | 'EASY'
export type JobType = 'SEDIMENT_EXTRACT' | 'EMBED_BACKFILL'
export type JobStatus = 'queued' | 'running' | 'done' | 'failed'
export type LlmPurpose =
  | 'VISION'
  | 'SPLIT'
  | 'SOLVE'
  | 'FOLLOWUP'
  | 'SEDIMENT'
  | 'SELFCHECK'
  | 'KEYWORD'
  | 'EMBED'
export type FileKind = 'page' | 'crop'
export type Relation = 'PREREQ' | 'RELATED'

/* ===== §2.5 分页包（唯一泛型） ===== */

export interface Paged<T> {
  items: T[]
  page: number
  size: number
  total: number
  hasNext: boolean
}

/* ===== §2.4 错误包 ===== */

export interface ApiErrorBody {
  code: string
  message: string
  /** 仅 6 个码有约定键（api-spec §2.4 v1.1）；其余为 null，取用前必须可选链。 */
  details: Record<string, unknown> | null
  traceId: string
}

/* ===== §3.1 用户 / §5.1 认证 ===== */

/**
 * 账号角色：`refactor-consolidated-001.md` §2 v1.28 计划落 `app_user.role`，
 * api-spec v1.25 尚未发布该字段 → 这里只做可选声明，缺失时由 `useAdminStore` 探测。
 */
export type AdminRole = 'USER' | 'ADMIN'

export interface Profile {
  subject: SubjectCode | null
  target: string | null
  level: string | null
}

export interface Me {
  id: number
  username: string
  displayName: string
  profile: Profile | null
  profileCompleted: boolean
  createdAt: string
  /** v1.28 计划字段；当前后端可能不下发，缺失时以「能力探测」为准（stores/admin.ts） */
  role?: AdminRole | null
}

export interface AuthSessionResult {
  userId: number
  username: string
  displayName: string
  accessToken: string
  refreshToken: string
  expiresIn: number
}

export interface AuthTokens {
  accessToken: string
  refreshToken: string
  expiresIn: number
}

/* ===== §3.3 page / §3.4 question ===== */

/** 题目结构块：api-spec §3.4 只约定 type 判别子，其余键由后端附加。 */
export interface StemBlock {
  type: 'text' | 'formula' | 'table' | 'image'
  [key: string]: unknown
}

/** POST /api/pages 与 GET /api/pages/{pageId} 响应里的题目条目（api-spec §5.2） */
/** 页面内相对位置（0~1 比例，x/y 为左上角）；api-spec v1.23 `split_bbox` */
export interface SplitBbox {
  x: number
  y: number
  w: number
  h: number
}

export interface PageQuestion {
  id: number
  orderIndex: number
  subject: SubjectCode
  stemMd: string
  stemBlocks: StemBlock[] | null
  /** v1.23 只读：识图阶段该题的模型自评置信度（0~1），null = 未提供；仅用于提示，不参与判定 */
  splitConfidence: number | null
  /** v1.23 只读：该题在原图上的相对位置（0~1 比例，x/y 为左上角），null = 未提供 */
  splitBbox: SplitBbox | null
  solveState: SolveState
  /**
   * v1.37 只读（A134）：解答完成时的首句（≤200 字），未完成/未解答为 null。
   * 用途只有一个——消息内题目卡直接显示答案，避免为了看一行答案逐题拉详情。
   */
  shortAnswer: string | null
}

export interface PageDetail {
  pageId: number
  status: PageStatus
  source: PageSource
  imageWidth: number | null
  imageHeight: number | null
  questionCount: number
  detectNote: string | null
  questions: PageQuestion[]
}

export interface CreatePageResult extends PageDetail {
  /** 幂等重放标记：true 时是成功分支，必须复用响应里的 pageId（api-spec §2.6 v1.1） */
  replayed: boolean
}

export interface Question {
  id: number
  pageId: number
  orderIndex: number
  subject: SubjectCode
  stemMd: string
  stemBlocks: StemBlock[] | null
  solveState: SolveState
  errorMessage: string | null
  latestSessionId: number | null
  sedimentId: number | null
  createSource: QuestionSource
  mergedFrom: number[] | null
  createdAt: string
  /** v1.37 只读（A134）：与 PageQuestion.shortAnswer 同源，solveState 为 done 时才有值 */
  shortAnswer: string | null
}

/* ===== §3.7 会话消息（api-spec §5.3 GET /api/sessions/{sessionId}/messages） ===== */

export interface MessageQuality {
  symbolCheck: boolean | null
  optionCheck: boolean | null
  multiSolveConsistent: boolean | null
  passed: boolean
}

export interface MessageRef {
  type: string
  id: number
  title: string
}

export interface SessionMessage {
  id: number
  sessionId: number
  parentMessageId: number | null
  /**
   * 这条消息挂着的页（api-spec §5.3，v1.32 入参 / v1.33 双写）。
   * 同一次挂页请求产生的 USER 与 ASSISTANT 两行值相同，前端不需要自己配对；
   * 闲聊消息与老消息为 null。
   */
  pageId?: number | null
  role: MessageRole
  contentMd: string | null
  anchors: Record<string, unknown> | null
  quality: MessageQuality | null
  refs: MessageRef[] | null
  tokensIn: number
  tokensOut: number
  model: string | null
  status: MessageStatus
  createdAt: string
}
/* ===== §6 SSE 事件负载（6 个真事件，逐字对齐 api-spec §6.2；`: ping` 不是事件） ===== */

export type SseEventName = 'meta' | 'status' | 'delta' | 'need_clarify' | 'done' | 'error'

export interface SseMetaPayload {
  sessionId: number
  messageId: number
  questionId: number | null
  intent: Intent
}

/** status 事件的 stage 取值（api-spec §6.2） */
export type SolveStage = 'retrieving' | 'solving' | 'selfcheck'

export interface SseStatusPayload {
  stage: SolveStage
}

export interface SseDeltaPayload {
  text: string
}

export interface SseNeedClarifyPayload {
  question: string
  options: string[] | null
}

export interface SseUsage {
  tokensIn: number
  tokensOut: number
}

export interface SseDonePayload {
  messageId: number
  usage: SseUsage
  /** CHAT 会话一定为 null（api-spec §6.2） */
  jobId: number | null
}

export interface SseErrorPayload {
  code: string
  message: string
}

/* ===== 上传状态机（frontend-guide §5.1：idle → compressing → uploading → parsing → ready） ===== */

export type UploadStage = 'idle' | 'compressing' | 'uploading' | 'parsing' | 'ready'

// ===== 沉淀（api-spec §5.5 / §3.5）===== 

/**
 * 闸门明细一条（§3.5，v1.23 起 `rule` 有八个取值）：
 * 前四条恒有；后四条是**可选行**（v1.20 加两条、v1.22 加第七值、v1.23 加第八值），
 * 条件不成立时整条不出现。
 * 前端必须「有就渲染、没有就照旧四行」，不得补空行。
 */
export interface GateReportEntry {
  rule: GateRule
  result: 'pass' | 'fail'
  reason: string
}

/**
 * api-spec v1.23 §3.10：八个取值。后四个是**可选规则**，条件不成立时整条不出现：
 * - `solvability`（可解性）失败 = **题面问题**（复核确认题面确实不足）
 * - `answerUniqueness`（答案唯一性）失败 = **答案问题**（题面含选项，但答案字母数与单选/多选判定不符）
 * - `answerOptionConsistency`（答案与选项一致，v1.22 第七值）失败 = **答案问题**
 *   （最终答案的字母与它抄写的选项原文不符）
 * - `noSolutionClaim`（无解断言，v1.23 第八值）失败 = **需人工确认**
 *   （结论声称无解/自相矛盾/不存在；与 `solvability` 不同，后者说的是「题面条件不足」）
 * 四者都可能落 `draft`，但用户要做的动作不同：换题面、改答案、确认题面是否真的无解。
 * 注意：v1.19 的 `optionCheck` 在 v1.20 改名（与 `MessageQuality.optionCheck`
 * 那个「三重自检·选项回代」字段同名不同义，两端只认新名）。
 */
export type GateRule =
  | 'confidence'
  | 'solutionDepth'
  | 'methodPresent'
  | 'errorCauseEvidence'
  | 'solvability'
  | 'answerUniqueness'
  | 'answerOptionConsistency'
  | 'noSolutionClaim'

/** 列表摘要（不含 solutionMd 全文） */
export interface SedimentSummary {
  id: number
  subject: SubjectCode
  stemMd: string
  methodMd: string | null
  status: SedimentStatus
  errorCauseSource: ErrorCauseSource
  knowledgePointIds: number[]
  confidence: number | null
  createdAt: string
  updatedAt: string
}

/** 完整对象（embedding 不下发） */
export interface Sediment extends SedimentSummary {
  questionId: number | null
  sessionId: number | null
  solutionMd: string | null
  finalAnswer: string | null
  pitfallsMd: string | null
  errorCauseMd: string | null
  version: number
  gateReport: GateReportEntry[] | null
  hiddenSnippetIds: number[]
}

export interface SimilarSediment {
  sedimentId: number
  stemMd: string
  similarity: number
}

// ===== 个人库（api-spec §5.6）=====

export interface LibraryNode {
  knowledgePointId: number
  code: string
  name: string
  level: number
  source: 'PUBLIC' | 'USER'
  sedimentCount: number
  mastery: Mastery | null
  children: LibraryNode[]
}

export interface LibraryTree {
  subject: SubjectCode
  nodes: LibraryNode[]
  unmountedCount: number
}

export interface KnowledgePointSediment {
  id: number
  stemMd: string
  methodMd: string | null
}

export interface PublicQuestionBrief {
  id: number
  stemMd: string
  difficulty: number
}

export interface KnowledgePointDetail {
  id: number
  code: string
  name: string
  subject: SubjectCode
  descriptionMd: string | null
  mastery: Mastery | null
  sampleCount: number
  sediments: KnowledgePointSediment[]
  publicQuestions: PublicQuestionBrief[]
}

// ===== 公共库（api-spec §5.8，只读）=====

export interface PublicKnowledgePointSummary {
  id: number
  code: string
  name: string
  subject: SubjectCode
  level: number
  parentId: number | null
}

export interface PublicKnowledgePointDetail {
  id: number
  code: string
  name: string
  subject: SubjectCode
  level: number
  descriptionMd: string | null
  aliases: string[] | null
  prereqIds: number[]
  relatedIds: number[]
  publicQuestionCount: number
}

/**
 * 公共题来源信息（实测 `GET /api/public/questions/{id}` 的 `provenance` 是对象，不是字符串）。
 * `verifiedBy` 为 `'pending'` 时前端显示灰色「待复核」小标，不阻断阅读/引用（todos-005 口径 20）。
 */
export interface PublicQuestionProvenance {
  url: string | null
  page: number | null
  year: number | null
  source: string | null
  verifiedBy: string | null
}

export interface PublicQuestion {
  id: number
  knowledgePointId: number
  subject: SubjectCode
  stemMd: string
  solutionMd: string | null
  answer: string | null
  methodMd: string | null
  pitfallsMd: string | null
  difficulty: number
  provenance: PublicQuestionProvenance | null
}

// ===== 卡片（api-spec §5.6）=====

export type CardItemRole = 'TYPICAL' | 'DETAIL'

/**
 * 卡片来源（api-spec §4.1 `cardOrigin`；v1.33 增第四值 `AUTO` —— 每日自动建卡，落库持久，
 * 与 `SUGGEST` 的内存指纹不是一回事）；旧数据可能缺失，读取方按 MANUAL 兜底。
 */
export type CardOrigin = 'MANUAL' | 'SEDIMENT' | 'SUGGEST' | 'AUTO'

export interface CardSummary {
  id: number
  title: string
  knowledgePointId: number | null
  sedimentCount: number
  origin?: CardOrigin | null
  updatedAt: string
}

export interface CardItem {
  sedimentId: number
  role: CardItemRole
  orderIndex: number
  stemMd: string
  methodMd: string | null
  status: SedimentStatus
}

export interface CardDetail {
  id: number
  title: string
  knowledgePointId: number | null
  summaryMd: string | null
  /** 缺少时按 MANUAL（手动创建）兜底，不报错 */
  origin?: CardOrigin | null
  items: CardItem[]
}

export interface CardSuggestionItem {
  sedimentId: number
  role: CardItemRole
  reason: string
}

export interface MergeablePair {
  fromId: number
  toId: number
  reason: string
}

export interface CardSuggestion {
  title: string
  knowledgePointId: number | null
  summaryMd: string
  items: CardSuggestionItem[]
  mergeablePairs: MergeablePair[]
}

// ===== 复习（api-spec §5.7）=====

export interface ReviewDueItem {
  reviewItemId: number
  sedimentId: number
  knowledgePointId: number
  stemMd: string
  methodMd: string | null
  dueAt: string
  intervalDays: number
  lastMastery: Mastery | null
  imageAvailable: boolean
}

export interface ReviewDueResponse {
  items: ReviewDueItem[]
  totalDue: number
}

export interface ReviewRecordOutcome {
  reviewItemId: number
  dueAt: string
  intervalDays: number
  masteryBefore: Mastery | null
  masteryAfter: Mastery | null
  knowledgePointId: number
  session: { doneCount: number; itemCount: number }
}

export interface ReviewSessionRecord {
  reviewItemId: number
  result: ReviewResult
  elapsedMs: number
  createdAt: string
}

export interface ReviewSessionDetail {
  id: number
  itemCount: number
  doneCount: number
  startedAt: string
  endedAt: string | null
  records: ReviewSessionRecord[]
}

export interface ReviewStats {
  dueToday: number
  learnedTotal: number
  masteryDistribution: Record<string, number>
  streakDays: number
  nextDueAt: string | null
}