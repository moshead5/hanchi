import { useEffect, useRef } from 'react'
import { Link, NavLink, Outlet, useLocation, useNavigate, useOutletContext } from 'react-router-dom'
import { api, logout, type Session } from '../api/client'
import type { Me } from '../api/types'
import { useLoad } from '../useLoad'
import { MAX_UNREAD, useUnread } from '../useUnread'
import NewNotification from './NewNotification'
import TrialBar from './TrialBar'

const MENU = {
  MEMBER: [
    ['/', '홈'],
    ['/transfer', '송금'],
    ['/schedules', '예약'],
    ['/history', '거래 내역'],
    ['/train', '기차표'],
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
export const useMe = () => useOutletContext<Shared>().me
export const useNotifications = () => useOutletContext<Shared>().unread

/** 보는 중에 새 알림이 오면 한 번 부른다. 돈이나 예약이 바뀌었을 수 있으므로, 그것을 보여주는 화면은 다시 불러온다. */
export function useOnArrival(onArrival: () => void) {
  const { arrived } = useNotifications()
  const seen = useRef(arrived)
  const latest = useRef(onArrival)
  latest.current = onArrival
  useEffect(() => {
    if (seen.current === arrived) return
    seen.current = arrived
    latest.current()
  }, [arrived])
}

interface Shared {
  me: ReturnType<typeof useLoad<Me>>
  unread: ReturnType<typeof useUnread>
}

function Bell({ count }: { count: number }) {
  const shown = count >= MAX_UNREAD ? `${MAX_UNREAD - 1}+` : count
  return (
    <Link
      to="/notifications"
      aria-label={count ? `알림, 안 읽은 알림 ${shown}개` : '알림'}
      title="알림"
      className="relative inline-flex size-11 shrink-0 items-center justify-center"
    >
      <svg width="24" height="24" viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
        <path d="M6 9a6 6 0 0 1 12 0c0 6 2.5 7.5 2.5 7.5h-17S6 15 6 9M10 20.5a2.3 2.3 0 0 0 4 0" />
      </svg>
      {count > 0 && (
        <span className="absolute top-0.5 left-6 min-w-5 rounded-full bg-coral px-1 text-center text-xs leading-5 font-semibold text-white tabular-nums">
          {shown}
        </span>
      )}
    </Link>
  )
}

export default function Layout({ session }: { session: Session }) {
  const me = useLoad(loadMe, [session.email, session.role])
  const member = session.role === 'MEMBER'
  const unread = useUnread(member)
  const train = useLoad(() => (member ? api<{ enabled: boolean }>('/api/v1/train') : Promise.resolve(null)), [member])
  const { pathname } = useLocation()
  const navigate = useNavigate()
  // 스스로 나갔으면 다음에 로그인하는 사람을 보던 화면으로 보내지 않는다.
  const leave = () => void logout().then(() => navigate('/login', { replace: true }))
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
            {MENU[session.role].filter(([to]) => to !== '/train' || train.data?.enabled).map(([to, name]) => (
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
            {member && <Bell count={unread.count} />}
            {!member ? (
              <span className="truncate font-semibold">{session.trial ? '관리자 체험' : '관리자'}</span>
            ) : (
              myName && (
                <Link to="/me" title="마이페이지" className="truncate py-2.5 font-semibold">
                  {myName}
                </Link>
              )
            )}
            <button type="button" onClick={leave} className="min-h-11 shrink-0 text-mute">
              {session.trial ? '체험 끝내기' : '로그아웃'}
            </button>
          </div>
        </div>
      </header>
      {session.trial && <TrialBar role={session.role} />}
      <Outlet context={{ me, unread } satisfies Shared} />
      {member && pathname !== '/notifications' && <NewNotification notification={unread.fresh} onClose={unread.dismiss} />}
      <footer className="mt-auto border-t border-line lg:group-has-data-split:hidden">
        <p className="mx-auto max-w-290 px-6 py-4.5 text-sm text-mute">
          가상 머니를 쓰는 학습용 프로젝트입니다. 실제 돈은 오가지 않습니다.
        </p>
      </footer>
    </div>
  )
}
