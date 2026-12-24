import { expect, test } from 'vitest'
import { hasNew } from './useUnread'

test('처음 불러온 알림은 새 알림이 아니다', () => {
  expect(hasNew(undefined, { count: 3, latestId: 9 })).toBe(false)
})

test('읽어서 줄어든 것은 새 알림이 아니다', () => {
  expect(hasNew({ count: 3, latestId: 9 }, { count: 1, latestId: 7 })).toBe(false)
  expect(hasNew({ count: 3, latestId: 9 }, { count: 0, latestId: null })).toBe(false)
})

test('첫 알림, 더 최근 알림, 번호가 작지만 늦게 온 알림을 모두 새 알림으로 본다', () => {
  expect(hasNew({ count: 0, latestId: null }, { count: 1, latestId: 5 })).toBe(true)
  expect(hasNew({ count: 100, latestId: 9 }, { count: 100, latestId: 10 })).toBe(true)
  expect(hasNew({ count: 1, latestId: 9 }, { count: 2, latestId: 9 })).toBe(true)
})
