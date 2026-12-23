import { NavLink, Outlet } from 'react-router-dom'
import { logout, type Session } from '../api/client'

const MENU = {
  MEMBER: [
    ['/', '홈'],
    ['/transfer', '송금'],
    ['/history', '거래 내역'],
  ],
  ADMIN: [['/admin/api-docs', 'API 문서']],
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

export default function Layout({ session }: { session: Session }) {
  return (
    <div className="flex min-h-dvh flex-col">
      <header className="border-b border-line">
        <div className="mx-auto flex max-w-290 flex-wrap items-center gap-x-7 gap-y-1 px-6 py-2">
          <NavLink to="/" aria-label="한치 첫 화면" className="inline-flex min-h-11 items-center text-sea">
            <Logo />
          </NavLink>
          <nav aria-label="주 메뉴" className="flex grow flex-wrap">
            {MENU[session.role].map(([to, name]) => (
              <NavLink
                key={to}
                to={to}
                end
                className="inline-flex min-h-11 items-center px-3.5 font-medium text-mute aria-[current=page]:font-semibold aria-[current=page]:text-ink aria-[current=page]:shadow-[inset_0_-3px_0_var(--color-sea)]"
              >
                {name}
              </NavLink>
            ))}
          </nav>
          <div className="flex min-w-0 items-center gap-4 text-[15px]">
            <span className="truncate font-semibold">{session.role === 'ADMIN' ? '관리자' : session.email}</span>
            <button type="button" onClick={() => void logout()} className="min-h-11 shrink-0 text-mute">
              로그아웃
            </button>
          </div>
        </div>
      </header>
      <Outlet />
      <footer className="mt-auto border-t border-line">
        <p className="mx-auto max-w-290 px-6 py-4.5 text-sm text-mute">
          가상 머니를 쓰는 학습용 프로젝트입니다. 실제 돈은 오가지 않습니다.
        </p>
      </footer>
    </div>
  )
}
