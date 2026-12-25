import type { Session } from './api/client'

type Role = Session['role']

const start = (role: Role) => (role === 'ADMIN' ? '/admin/members' : '/')

/** 사이트 안의 경로만 돌려준다. 브라우저는 //나 /\로 시작하는 주소를 다른 사이트로 읽으므로 글자가 아니라 해석한 결과로 본다. */
export function safePath(next: string | null): string | null {
  if (!next?.startsWith('/')) return null
  const base = 'http://in.invalid'
  try {
    const url = new URL(next, base)
    return url.origin === base && !url.pathname.startsWith('//') ? url.pathname + url.search + url.hash : null
  } catch {
    return null
  }
}

/** 로그인한 뒤에 갈 곳. 원래 가려던 화면을 이 역할로 볼 수 없으면 첫 화면으로 간다. */
export function afterLogin(role: Role, search: string): string {
  const next = safePath(new URLSearchParams(search).get('next'))
  if (!next) return start(role)
  // 기차표는 관리자에게도 회원 계정이 필요하다고 알려 준다.
  const open = /^\/train(?=[?#]|$)/.test(next) || /^\/admin(?=[/?#]|$)/.test(next) === (role === 'ADMIN')
  return open ? next : start(role)
}

/** 로그인이나 가입 화면의 주소에 돌아올 곳을 붙인다. 첫 화면이면 붙이지 않는다. */
export const withNext = (to: string, next: string | null) =>
  next && next !== '/' ? `${to}?next=${encodeURIComponent(next)}` : to
