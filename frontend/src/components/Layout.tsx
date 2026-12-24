import { Link, NavLink, Outlet, useOutletContext } from 'react-router-dom'
import { api, logout, type Session } from '../api/client'
import type { Me } from '../api/types'
import { useLoad } from '../useLoad'

const MENU = {
  MEMBER: [
    ['/', '홈'],
    ['/transfer', '송금'],
    ['/schedules', '예약'],
    ['/history', '거래 내역'],
    ['/me', '마이페이지'],
  ],
  ADMIN: [
    ['/admin/members', '회원 관리'],
    ['/admin/settlements', '정산'],
    ['/admin/simulation', '동시 송금'],
    ['/admin/audit-logs', '관리 기록'],
    ['/admin/server-status', '서버 상태'],
    ['/admin/api-docs', 'API 문서'],
  ],
} as const

export function Logo() {
  return (
    <span className="inline-flex items-center gap-2.5 text-[22px] font-bold">
      <svg width="26" height="26" viewBox="0 0 26 26" aria-hidden="true">
        <path d="M2 4v18M24 4v18M7.5 9v8M13 6v14M18.5 9v8" fill="none" stroke="currentColor" strokeWidth="2.4" />
      </svg>
      한치
    </span>
  )
}

const loadMe = () => api<Me>('/api/v1/members/me')

/** 위쪽 이름과 마이페이지가 같은 정보를 쓴다. 이름을 바꾸고 reload하면 둘 다 바뀐다. */
export const useMe = () => useOutletContext<ReturnType<typeof useLoad<Me>>>()

export default function Layout({ session }: { session: Session }) {
  const me = useLoad(loadMe, [session.email])
  // 이름을 못 불러오면 이메일을 보여준다. 불러오는 동안에는 글자가 바뀌어 보이지 않게 비워 둔다.
  const myName = me.data?.name ?? (me.error ? session.email : null)
  return (
    <div className="group flex min-h-dvh flex-col lg:has-data-split:h-dvh">
      <header className="border-b border-line">
        <div className="mx-auto flex max-w-290 flex-wrap items-center gap-x-7 gap-y-1 px-6 py-2">
          <NavLink to="/" aria-label="한치 첫 화면" className="inline-flex min-h-11 items-center text-sea">
            <Logo />
          </NavLink>
          <nav aria-label="주 메뉴" className="flex grow flex-wrap max-sm:order-last max-sm:-ml-2 max-sm:w-full">
            {MENU[session.role].map(([to, name]) => (
              <NavLink
                key={to}
                to={to}
                end
                className="inline-flex min-h-11 items-center px-3.5 font-medium max-sm:px-2 text-mute aria-[current=page]:font-semibold aria-[current=page]:text-ink aria-[current=page]:shadow-[inset_0_-3px_0_var(--color-sea)]"
              >
                {name}
              </NavLink>
            ))}
          </nav>
          <div className="flex min-w-0 items-center gap-4 text-[15px] max-sm:ml-auto">
            {session.role === 'ADMIN' ? (
              <span className="truncate font-semibold">관리자</span>
            ) : (
              myName && (
                <Link to="/me" title="마이페이지" className="truncate py-2.5 font-semibold">
                  {myName}
                </Link>
              )
            )}
            <button type="button" onClick={() => void logout()} className="min-h-11 shrink-0 text-mute">
              로그아웃
            </button>
          </div>
        </div>
      </header>
      <Outlet context={me} />
      <footer className="mt-auto border-t border-line lg:group-has-data-split:hidden">
        <p className="mx-auto max-w-290 px-6 py-4.5 text-sm text-mute">
          가상 머니를 쓰는 학습용 프로젝트입니다. 실제 돈은 오가지 않습니다.
        </p>
      </footer>
    </div>
  )
}
