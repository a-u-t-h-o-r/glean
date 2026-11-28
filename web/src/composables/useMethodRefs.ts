import { getMessageTrace } from '@/api/trace'
import type { MessageRef } from '@/api/types'

/** 参考方法：一期只渲染方法层，`title` 是知识点 code。 */
export interface MethodRef {
  id: number | null
  code: string
}

/** 后端上限 2 条（SolveService METHOD_INJECTION_LIMIT），前端不折叠 */
const MAX_ITEMS = 2

function toMethodRef(source: { id?: number | null; title?: string | null }): MethodRef | null {
  const code = (source.title ?? '').trim()
  if (!code) return null
  return { id: typeof source.id === 'number' ? source.id : null, code }
}

/**
 * 从消息自带的 refs 取（详情页 `GET /api/sessions/{id}/messages` 已经带了同一份数据），
 * 这条路径**不发任何请求**——注入关时 refs 为空，整行不渲染、也不会去打 trace。
 */
export function methodRefsFromMessageRefs(refs: MessageRef[] | null | undefined): MethodRef[] {
  if (!refs || refs.length === 0) return []
  return refs
    .filter((item) => item.type === 'method')
    .map((item) => toMethodRef(item))
    .filter((item): item is MethodRef => item !== null)
    .slice(0, MAX_ITEMS)
}

/** 按 messageId 缓存：同一消息重复进入不重复请求；失败一律降级成空数组（静默）。 */
const cache = new Map<number, Promise<MethodRef[]>>()

/**
 * 注入开关默认关闭（api-spec v1.16 / A61 默认 false）。第一次 trace 若一条 method 都没有，
 * 说明开关没开，之后本次会话不再请求——注入关时只有**第一次**会发一次请求，
 * 而不是每道题都发（后续可让后端在 meta/enums 暴露开关，彻底做到 0 次）。
 */
let injectionSeenOff = false

/** 串行化探测：并发出现的多条消息排队，第二条一定能看到第一条得出的「开关关着」结论 */
let gate: Promise<unknown> = Promise.resolve()
function enqueue<T>(task: () => Promise<T>): Promise<T> {
  const run = gate.then(task, task)
  gate = run.then(
    () => undefined,
    () => undefined,
  )
  return run
}

function extract(trace: { sources?: { type: string; id?: number; title?: string }[] | null }): MethodRef[] {
  return (trace.sources ?? [])
    .filter((source) => source.type === 'method')
    .map((source) => toMethodRef(source))
    .filter((item): item is MethodRef => item !== null)
    .slice(0, MAX_ITEMS)
}

export function loadMethodRefs(messageId: number): Promise<MethodRef[]> {
  const hit = cache.get(messageId)
  if (hit) return hit
  const pending = enqueue(async () => {
    if (injectionSeenOff) return [] as MethodRef[]
    try {
      const methods = extract(await getMessageTrace(messageId))
      if (methods.length === 0) injectionSeenOff = true
      return methods
    } catch {
      // 失败静默：不渲染、不弹错，也不把「失败」当成开关关着
      return [] as MethodRef[]
    }
  })
  cache.set(messageId, pending)
  return pending
}

/** 只测试用：清掉缓存 */
export function clearMethodRefsCache(): void {
  cache.clear()
  injectionSeenOff = false
  gate = Promise.resolve()
}