import { expect, test } from 'vitest'
import { afterLogin, safePath, withNext } from './next'

const go = (role: 'MEMBER' | 'ADMIN', next: string) => afterLogin(role, `?next=${encodeURIComponent(next)}`)

test('사이트 안의 경로는 물음표 뒤까지 그대로 둔다', () => {
  expect(safePath('/history?page=2#top')).toBe('/history?page=2#top')
})

test.each(['https://evil.test', '//evil.test', '/\\evil.test', '/\t/evil.test', '/.//evil.test', 'javascript:alert(1)', 'train', '', null])(
  '다른 사이트로 갈 수 있는 주소 %j는 버린다',
  (next) => expect(safePath(next)).toBeNull(),
)

test('원래 가려던 화면으로 가고, 없거나 볼 수 없으면 첫 화면으로 간다', () => {
  expect(go('MEMBER', '/train')).toBe('/train')
  expect(go('MEMBER', '/admin/members')).toBe('/')
  expect(go('MEMBER', '//evil.test')).toBe('/')
  expect(go('ADMIN', '/admin/audit-logs')).toBe('/admin/audit-logs')
  expect(go('ADMIN', '/history')).toBe('/admin/members')
  expect(afterLogin('MEMBER', '')).toBe('/')
})

test('관리자도 기차표에는 간다', () => {
  expect(go('ADMIN', '/train')).toBe('/train')
})

test('첫 화면은 주소에 붙이지 않는다', () => {
  expect(withNext('/login', '/')).toBe('/login')
  expect(withNext('/login', '/train')).toBe('/login?next=%2Ftrain')
})
