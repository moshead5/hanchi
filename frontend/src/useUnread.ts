import { useCallback, useEffect, useRef, useState } from 'react'
import { api } from './api/client'
import type { Notification, NotificationPage, Unread } from './api/types'

const INTERVAL = 10_000
/** 서버가 100개까지만 센다. */
export const MAX_UNREAD = 100

/** 처음 불러온 것은 이미 있던 알림이라 새 알림으로 보지 않는다. */
export const hasNew = (before: Unread | undefined, now: Unread) =>
  before !== undefined && (now.count > before.count || (now.latestId ?? 0) > (before.latestId ?? 0))

/**
 * 안 읽은 알림 수를 10초마다 확인한다. 다른 탭을 보는 동안에는 쉬고, 돌아오면 바로 확인한다.
 * arrived는 새 알림이 올 때마다 늘어나고, fresh는 방금 온 알림 중 가장 최근 것이다.
 */
export function useUnread(enabled: boolean) {
  const [state, setState] = useState<{ count: number; arrived: number; fresh?: Notification }>({ count: 0, arrived: 0 })
  const last = useRef<Unread>(undefined)
  const latestCall = useRef(0)

  const check = useCallback(async () => {
    const call = ++latestCall.current
    try {
      const now = await api<Unread>('/api/v1/notifications/unread')
      if (call !== latestCall.current) return
      const isNew = hasNew(last.current, now)
      const fresh = isNew ? (await api<NotificationPage>('/api/v1/notifications?size=1')).notifications[0] : undefined
      if (call !== latestCall.current) return
      last.current = now
      setState((old) => ({
        count: now.count,
        arrived: old.arrived + (isNew ? 1 : 0),
        // 모두 읽었으면 떠 있던 새 알림도 내린다.
        fresh: isNew ? fresh : now.count ? old.fresh : undefined,
      }))
    } catch {
      // 다음 차례에 다시 확인한다. 알림을 못 불러왔다고 하던 일을 방해하지 않는다.
    }
  }, [])

  useEffect(() => {
    if (!enabled) return
    const checkIfVisible = () => {
      if (document.visibilityState === 'visible') void check()
    }
    checkIfVisible()
    const timer = setInterval(checkIfVisible, INTERVAL)
    document.addEventListener('visibilitychange', checkIfVisible)
    return () => {
      latestCall.current++ // 화면을 떠난 뒤 온 응답은 버린다.
      clearInterval(timer)
      document.removeEventListener('visibilitychange', checkIfVisible)
    }
  }, [enabled, check])

  const dismiss = useCallback(() => setState((old) => ({ ...old, fresh: undefined })), [])
  return { ...state, check, dismiss }
}
