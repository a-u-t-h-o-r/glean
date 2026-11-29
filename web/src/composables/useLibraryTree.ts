import { getLibraryTree } from '@/api/library'
import type { LibraryNode, Mastery } from '@/api/types'

/**
 * 知识点树的「一次加载、多处复用」索引（B96）。
 *
 * 为什么要有它：沉淀列表的掌握度是**知识点维度**的数据（`GET /api/sediments` 的 DTO 里没有 mastery，
 * 契约 §5.5 v1.34 明确由前端按 `knowledgePointIds` 映射），而个人库页面本来就要拉一次树来翻译
 * 知识点名称。两处各拉一次会变成 2 次请求，所以这里做模块级缓存：
 * 同一次页面生命周期内 `GET /api/library/tree` 只发一次，谁先要谁触发，后来者直接拿缓存。
 *
 * 失败语义：拿不到树时缓存一个**空索引**并停止重试，调用方整列降级成「—」，
 * 不让每一行各发一次请求（todos-032 §3 判据 2）。要重试就显式 `loadLibraryTreeIndex(true)`。
 */
export interface LibraryTreeIndex {
  /** knowledgePointId → 名称（列表里翻译 `knowledgePointIds` 用） */
  names: Record<number, string>
  /** knowledgePointId → 掌握度（0..3，或 null 表示还没复习样本） */
  mastery: Record<number, Mastery | null>
  /** 扁平顺序列表（筛选下拉、窄屏跳转用） */
  items: { id: number; name: string }[]
}

const EMPTY_INDEX: LibraryTreeIndex = { names: {}, mastery: {}, items: [] }

let cached: LibraryTreeIndex | null = null
let inflight: Promise<LibraryTreeIndex> | null = null

function walk(nodes: LibraryNode[], index: LibraryTreeIndex): void {
  for (const node of nodes) {
    index.names[node.knowledgePointId] = node.name
    index.mastery[node.knowledgePointId] = node.mastery
    index.items.push({ id: node.knowledgePointId, name: node.name })
    if (node.children && node.children.length > 0) walk(node.children, index)
  }
}

export function loadLibraryTreeIndex(force = false): Promise<LibraryTreeIndex> {
  if (force) {
    cached = null
    inflight = null
  }
  if (cached) return Promise.resolve(cached)
  if (inflight) return inflight

  inflight = (async () => {
    try {
      const data = await getLibraryTree()
      const index: LibraryTreeIndex = { names: {}, mastery: {}, items: [] }
      walk(data.nodes, index)
      cached = index
      return index
    } catch {
      // 失败也缓存空索引：调用方降级成「—」，但不会因此每行重试
      cached = EMPTY_INDEX
      return EMPTY_INDEX
    } finally {
      inflight = null
    }
  })()

  return inflight
}

/**
 * 按沉淀挂的知识点取掌握度**最大值**（todos-032 §3：多知识点取最大）。
 * 无知识点、树里查不到、掌握度为 null 都返回 null —— 由调用方显示「—」。
 */
export function masteryOf(index: LibraryTreeIndex | null, knowledgePointIds: number[] | null | undefined): Mastery | null {
  if (!index || !knowledgePointIds || knowledgePointIds.length === 0) return null
  let best: Mastery | null = null
  for (const id of knowledgePointIds) {
    const value = index.mastery[id]
    if (typeof value === 'number' && (best === null || value > best)) best = value
  }
  return best
}

/** 测试与「刷新学科」用：丢掉缓存，下次调用重新拉 */
export function resetLibraryTreeIndex(): void {
  cached = null
  inflight = null
}
