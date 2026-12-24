import { useEffect, useRef } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../api/client'
import type { Notification, NotificationPage } from '../api/types'
import { useNotifications } from '../components/Layout'
import { Alert, Loading, secondary } from '../components/ui'
import { day, time } from '../format'
import { usePages } from '../usePages'

export default function Notifications() {
  const { arrived, check, dismiss } = useNotifications()
  const { pages, error, reload, hasNext, loadMore, more } = usePages<NotificationPage>('/api/v1/notifications?size=20')
  const notifications = pages?.flatMap((p) => p.notifications)

  // 이 화면을 보는 중에 새 알림이 오면 목록에도 바로 넣는다.
  const shown = useRef(arrived)
  useEffect(() => {
    if (shown.current === arrived) return
    shown.current = arrived
    reload()
  }, [arrived, reload])

  // 여기서 본 알림이 다른 화면으로 옮긴 뒤에 다시 뜨지 않게 한다.
  useEffect(dismiss, [arrived, dismiss])

  // 화면에 보여준 알림만 읽음으로 바꾼다. "새 알림" 표시는 이번에 보는 동안 그대로 둔다.
  const sent = useRef(new Set<number>())
  useEffect(() => {
    const ids = (notifications ?? []).filter((n) => !n.read && !sent.current.has(n.notificationId)).map((n) => n.notificationId).slice(0, 100)
    if (!ids.length) return
    ids.forEach((id) => sent.current.add(id))
    api('/api/v1/notifications/read', { method: 'POST', body: { notificationIds: ids } }).then(check, () =>
      // 실패하면 화면이 다시 그려질 때 다시 보낸다. 안 읽은 수를 확인할 때마다 그려진다.
      ids.forEach((id) => sent.current.delete(id)),
    )
  }, [notifications, check])

  return (
    <main className="mx-auto flex w-full max-w-180 flex-col gap-6 px-6 pt-8 pb-12">
      <h1 className="text-[34px] leading-tight font-bold">알림</h1>
      {error && <Alert onRetry={reload}>{error}</Alert>}
      {!notifications && !error && <Loading />}
      {notifications?.length === 0 && (
        <p className="border-t-2 border-ink py-6 text-mute">아직 알림이 없습니다. 돈을 받으면 여기에 알려 드립니다.</p>
      )}
      {!!notifications?.length && (
        <ul className="border-t-2 border-ink">
          {notifications.map((n) => (
            <li key={n.notificationId} className="border-b border-line">
              <Item to={target(n)}>
                <span className="flex flex-wrap items-baseline justify-between gap-x-4">
                  <span className="font-semibold">
                    {n.title}
                    {!n.read && <span className="ml-2 text-sm text-coral">새 알림</span>}
                  </span>
                  <span className="text-sm text-mute">
                    {day(n.createdAt)} {time(n.createdAt)}
                  </span>
                </span>
                <span className="mt-0.5 block wrap-anywhere">{n.body}</span>
              </Item>
            </li>
          ))}
        </ul>
      )}
      {more.error && <Alert>{more.error}</Alert>}
      {hasNext && (
        <button type="button" onClick={loadMore} disabled={more.busy} className={`${secondary} w-full`}>
          {more.busy ? '불러오는 중' : '이전 알림 더 보기'}
        </button>
      )}
    </main>
  )
}

/** 눌렀을 때 열 화면. 보내지 못한 예약은 거래 내역에 없으므로 예약 화면을 연다. */
const target = ({ type, accountNo }: Notification) =>
  type.startsWith('SCHEDULE_') ? '/schedules' : accountNo && `/history?account=${accountNo}`

function Item({ to, children }: { to: string | null; children: React.ReactNode }) {
  const style = 'block px-2 py-3.5'
  return to ? (
    <Link to={to} className={`${style} hover:bg-mist`}>
      {children}
    </Link>
  ) : (
    <div className={style}>{children}</div>
  )
}
