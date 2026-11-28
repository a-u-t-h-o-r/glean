import { apiFetch } from './request'

/** `GET /api/trace/messages/{messageId}` 的 sources 项（api-spec §5.9、SolveService:268）。 */
export interface TraceSource {
  /** 目前只有 `method`（A60 方法层注入）；publicQuestion/sediment/knowledgePoint 一期不消费 */
  type: string
  id?: number
  /** 方法层的 title 是知识点 code，如 MATH.CALC.DIFF.CHAIN */
  title?: string
  used?: boolean
}

export interface MessageTrace {
  messageId: number
  model: string | null
  tokensIn: number | null
  tokensOut: number | null
  latencyMs: number | null
  sources: TraceSource[] | null
  quality: unknown
}

/** 某条回答的来源与质量。失败由调用方兜底（本文件不吞错）。 */
export function getMessageTrace(messageId: number): Promise<MessageTrace> {
  return apiFetch<MessageTrace>(`/trace/messages/${messageId}`)
}
