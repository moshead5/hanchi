import { useEffect } from 'react'
import { Link } from 'react-router-dom'
import type { Notification } from '../api/types'

const VISIBLE_MS = 8_000

/** 방금 온 알림을 화면 아래에 잠깐 띄운다. 사라져도 위쪽 종 표시와 알림 화면에 남는다. */
export default function NewNotification({ notification, onClose }: { notification?: Notification; onClose: () => void }) {
  const id = notification?.notificationId
  useEffect(() => {
    if (!id) return
    const timer = setTimeout(onClose, VISIBLE_MS)
    return () => clearTimeout(timer)
  }, [id, onClose])

  return (
    <div role="status" className="pointer-events-none fixed inset-x-0 bottom-0 z-20 flex justify-center p-4 sm:justify-end sm:p-6">
      {notification && (
        <div key={id} className="rise pointer-events-auto flex w-full max-w-100 items-start gap-2 rounded-sm bg-deep p-4 text-white shadow-lg">
          <Link to="/notifications" className="min-w-0 grow">
            <strong className="block font-semibold text-peach">{notification.title}</strong>
            <span className="wrap-anywhere">{notification.body}</span>
          </Link>
          <button type="button" onClick={onClose} className="-my-2 -mr-2 min-h-11 shrink-0 px-3 text-foam">
            닫기
          </button>
        </div>
      )}
    </div>
  )
}
