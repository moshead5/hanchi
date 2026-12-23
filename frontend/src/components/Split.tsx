import type { ReactNode, Ref } from 'react'

export const splitItem =
  'min-h-13.5 w-full px-2.5 py-1.5 text-left -outline-offset-3 hover:bg-white/60 aria-[current=true]:bg-sea aria-[current=true]:text-white'

interface SplitProps {
  listLabel: string
  /** 목록 위에 고정되는 검색란. */
  top: ReactNode
  list: ReactNode
  detailLabel: string
  detailRef: Ref<HTMLElement>
  children: ReactNode
}

/**
 * 왼쪽은 목록, 오른쪽은 고른 항목의 상세인 관리자 화면의 틀.
 * PC에서는 페이지 대신 두 영역이 각자 스크롤된다. Layout이 data-split을 보고 높이를 화면에 맞춘다.
 * 오른쪽 여백은 스크롤바 자리만큼 줄여 위쪽 메뉴와 끝을 맞춘다.
 * 좁은 화면에서는 위아래로 놓이고 페이지가 스크롤된다.
 */
export default function Split({ listLabel, top, list, detailLabel, detailRef, children }: SplitProps) {
  return (
    <main
      data-split
      className="grow [--edge:calc(max(0px,(100vw-72.5rem)/2)+1.5rem)] lg:grid lg:min-h-0 lg:grid-cols-[calc(var(--edge)+364px)_minmax(0,1fr)] lg:grid-rows-[minmax(0,1fr)]"
    >
      <div className="flex flex-col bg-mist px-6 pt-8 max-lg:pb-8 lg:min-h-0 lg:pt-6 lg:pr-0 lg:pl-(--edge)">
        <div className="lg:pr-6">{top}</div>
        <nav
          aria-label={listLabel}
          className="overflow-y-auto max-lg:max-h-80 max-lg:border-b max-lg:border-reef lg:min-h-0 lg:grow lg:pr-3.5 lg:pb-3 lg:[scrollbar-gutter:stable] lg:[scrollbar-color:#8fb9cc_transparent] lg:[scrollbar-width:thin]"
        >
          {list}
        </nav>
      </div>
      <article
        ref={detailRef}
        aria-label={detailLabel}
        className="flex min-w-0 flex-col gap-8 px-6 pt-8 pb-14 *:shrink-0 lg:overflow-y-auto lg:pt-6 lg:pr-[calc(var(--edge)-15px)] lg:pl-10 lg:[scrollbar-gutter:stable]"
      >
        {children}
      </article>
    </main>
  )
}

/** 새로 고른 상세를 처음부터 보여준다. 좁은 화면에서는 목록 아래에 있는 상세로 내려간다. */
export function reveal(detail: HTMLElement | null) {
  detail?.scrollTo({ top: 0 })
  if (window.matchMedia('(max-width: 1023px)').matches) detail?.scrollIntoView({ block: 'start' })
}
