import type { ReactNode } from 'react'

/** 왼쪽은 목록, 오른쪽은 고른 항목의 상세인 관리자 화면의 틀. */
export const splitMain =
  'mx-auto grid w-full max-w-290 grow grid-rows-[auto_1fr] gap-x-10 px-6 lg:grid-cols-[364px_minmax(0,1fr)]'
export const splitDetail = 'flex min-w-0 flex-col gap-8 pt-8 pb-14'
export const splitItem =
  'min-h-13.5 w-full px-2.5 py-1.5 text-left -outline-offset-3 hover:bg-white/60 aria-[current=true]:bg-sea aria-[current=true]:text-white'

/** 바탕을 화면 왼쪽 끝까지 깔아 흰 바탕인 상세와 나눈다. PC에서는 화면에 붙어 목록만 따로 스크롤된다. */
export function ListPanel({ label, top, children }: { label: string; top: ReactNode; children: ReactNode }) {
  return (
    <div className="relative min-w-0 bg-mist max-lg:-mx-6 max-lg:px-6 lg:row-span-2 lg:pr-3 lg:before:absolute lg:before:inset-y-0 lg:before:right-full lg:before:w-screen lg:before:bg-mist">
      <div className="flex flex-col pt-8 max-lg:pb-8 lg:sticky lg:top-0 lg:h-dvh">
        <div className="lg:pr-3">{top}</div>
        <nav aria-label={label} className="min-h-0 overflow-y-auto lg:pr-3 lg:pb-3 lg:[scrollbar-width:thin] max-lg:max-h-80 max-lg:border-b max-lg:border-reef">
          {children}
        </nav>
      </div>
    </div>
  )
}

/** 상세가 위로 지나갔거나, 좁은 화면이라 목록 아래에 있으면 상세가 보이게 옮긴다. */
export function reveal(detail: HTMLElement | null) {
  const top = detail?.getBoundingClientRect().top ?? 0
  if (top < 0 || window.matchMedia('(max-width: 1023px)').matches) detail?.scrollIntoView({ block: 'start' })
}
