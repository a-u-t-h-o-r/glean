import { ref, type Ref } from 'vue'

/**
 * matchMedia 封装：只在需要 JS 参与布局（抽屉开合）时使用，
 * 纯视觉断点交给 CSS 媒体查询（docs/frontend-guide.md §14）。
 */
export function useMediaQuery(query: string): Ref<boolean> {
  const mql = window.matchMedia(query)
  const matches = ref(mql.matches)
  const onChange = (event: MediaQueryListEvent): void => {
    matches.value = event.matches
  }
  mql.addEventListener('change', onChange)
  return matches
}

export const BREAKPOINTS = {
  desktop: '(min-width: 1440px)',
  medium: '(min-width: 1024px) and (max-width: 1439px)',
  narrow: '(min-width: 768px) and (max-width: 1023px)',
  mobile: '(max-width: 767px)',
  /** 侧栏变为抽屉的临界点：< 1024px（§14） */
  drawer: '(max-width: 1023px)',
  /** 右侧上下文栏只在 ≥1440px 出现 */
  rail: '(min-width: 1440px)',
} as const
