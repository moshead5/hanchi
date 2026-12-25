import type { Tokens } from './types'

/** 서버가 거절한 요청. message는 서버가 준 문장을 그대로 보여준다. */
export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
    message: string,
  ) {
    super(message)
  }

  /** 처리됐는지 알 수 없어 같은 멱등키로 다시 보내야 하는 오류 */
  get uncertain() {
    return this.status === 0 || this.status >= 500
  }
}

export interface Session {
  email: string
  role: 'MEMBER' | 'ADMIN'
  accessToken: string
  /** 체험은 Refresh Token을 받지 않는다. */
  refreshToken?: string
  /** 비밀번호 없이 둘러보는 중이면 있다. receiver는 송금해 볼 수 있는 계좌번호 */
  trial?: { receiver: string | null }
}

const STORAGE_KEY = 'hanchi.session'
const listeners = new Set<() => void>()
let session: Session | null = load()
let refreshing: Promise<boolean> | null = null

function load(): Session | null {
  try {
    return JSON.parse(sessionStorage.getItem(STORAGE_KEY) ?? 'null')
  } catch {
    return null
  }
}

export const getSession = () => session

export function subscribe(listener: () => void) {
  listeners.add(listener)
  return () => {
    listeners.delete(listener)
  }
}

/** 창을 닫으면 로그아웃되도록 sessionStorage에 둔다. */
export function setSession(next: Session | null) {
  session = next
  if (next) sessionStorage.setItem(STORAGE_KEY, JSON.stringify(next))
  else sessionStorage.removeItem(STORAGE_KEY)
  listeners.forEach((listener) => listener())
}

function claimsOf(accessToken: string): { role?: string; exp?: number } {
  const payload = accessToken.split('.')[1] ?? ''
  return JSON.parse(atob(payload.replace(/-/g, '+').replace(/_/g, '/')))
}

export function roleOf(accessToken: string): Session['role'] {
  const claims = claimsOf(accessToken)
  return claims.role === 'ADMIN' || claims.role === 'TRIAL_ADMIN' ? 'ADMIN' : 'MEMBER'
}

export interface RequestOptions {
  method?: string
  body?: unknown
  headers?: Record<string, string>
}

async function send(path: string, { method = 'GET', body, headers }: RequestOptions, token?: string) {
  try {
    return await fetch(path, {
      method,
      headers: {
        ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
        ...(token ? { Authorization: `Bearer ${token}` } : {}),
        ...headers,
      },
      body: body === undefined ? undefined : JSON.stringify(body),
    })
  } catch {
    throw new ApiError(0, 'NETWORK', '서버에 연결하지 못했습니다. 잠시 후 다시 시도해 주세요.')
  }
}

async function read<T>(response: Response): Promise<T> {
  const text = await response.text().catch(() => null)
  if (text === null) throw new ApiError(0, 'NETWORK', '응답을 받지 못했습니다. 잠시 후 다시 시도해 주세요.')
  let data
  try {
    data = text ? JSON.parse(text) : undefined
  } catch {
    data = undefined
  }
  if (!response.ok) {
    throw new ApiError(
      response.status,
      data?.code ?? 'UNKNOWN',
      data?.message ?? '서버에서 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.',
    )
  }
  return data as T
}

/**
 * Refresh Token은 한 번 쓰면 폐기되고, 폐기된 토큰을 다시 보내면 모든 로그인이 풀린다.
 * 여러 요청이 동시에 401을 받아도 재발급은 한 번만 하도록 진행 중인 요청을 함께 기다린다.
 */
function refresh(): Promise<boolean> {
  refreshing ??= (async () => {
    const current = session
    if (!current) return false
    // 체험 시간이 끝났다. 로그인 화면으로 돌아간다.
    if (!current.refreshToken) {
      setSession(null)
      return false
    }
    try {
      const tokens = await read<Tokens>(
        await send('/api/v1/auth/refresh', { method: 'POST', body: { refreshToken: current.refreshToken } }),
      )
      // 재발급을 기다리는 동안 로그아웃했으면 되살리지 않는다.
      if (session !== current) return false
      setSession({ ...current, accessToken: tokens.accessToken, refreshToken: tokens.refreshToken })
      return true
    } catch (error) {
      if (error instanceof ApiError && error.uncertain) throw error
      if (session === current) setSession(null)
      return false
    }
  })().finally(() => {
    refreshing = null
  })
  return refreshing
}

/** 로그인한 사용자로 요청한다. Access Token이 만료됐으면 한 번 재발급받아 같은 요청을 다시 보낸다. */
export async function authorized(path: string, options: RequestOptions = {}): Promise<Response> {
  const token = session?.accessToken
  const response = await send(path, options, token)
  if (response.status !== 401 || !session) return response
  if (session.accessToken === token && !(await refresh())) return response
  return send(path, options, session?.accessToken)
}

/** 직접 요청을 보내지 않는 곳(Swagger UI)에 줄 토큰. 곧 만료되면 먼저 재발급받는다. */
export async function freshToken(): Promise<string | undefined> {
  const expires = session ? claimsOf(session.accessToken).exp : undefined
  if (expires !== undefined && expires * 1000 - Date.now() < 30_000) await refresh()
  return session?.accessToken
}

export async function api<T>(path: string, options?: RequestOptions): Promise<T> {
  return read<T>(await authorized(path, options))
}

/** 로그인 없이, 또는 지정한 토큰으로 요청한다. */
export async function publicApi<T>(path: string, options: RequestOptions = {}, token?: string): Promise<T> {
  return read<T>(await send(path, options, token))
}

export async function login(email: string, password: string) {
  const tokens = await publicApi<Tokens>('/api/v1/auth/login', { method: 'POST', body: { email, password } })
  setSession({
    email,
    role: roleOf(tokens.accessToken),
    accessToken: tokens.accessToken,
    refreshToken: tokens.refreshToken,
  })
}

const requestTrial = (role: Session['role']) =>
  publicApi<{ accessToken: string; receiverAccountNo: string | null }>('/api/v1/auth/trial', {
    method: 'POST',
    body: { role: role === 'ADMIN' ? 'ADMIN' : 'USER' },
  })

/** 가입하지 않고 둘러본다. 관리자 화면은 보기만 할 수 있다. */
export async function startTrial(role: Session['role']) {
  const { accessToken, receiverAccountNo } = await requestTrial(role)
  setSession({ email: '체험 계정', role: roleOf(accessToken), accessToken, trial: { receiver: receiverAccountNo } })
}

/** 로그인은 그대로 두고 체험 회원의 토큰만 받는다. */
export const trialMemberToken = async () => (await requestTrial('MEMBER')).accessToken

/** 비밀번호를 바꾸면 서버가 모든 기기의 토큰을 없애므로, 함께 받은 새 토큰으로 로그인을 이어 간다. */
export async function changePassword(currentPassword: string, newPassword: string) {
  const { accessToken, refreshToken } = await api<Tokens>('/api/v1/auth/password', {
    method: 'PUT',
    body: { currentPassword, newPassword },
  })
  if (session) setSession({ ...session, accessToken, refreshToken })
}

/** 서버의 토큰 폐기에 실패해도 이 창에서는 로그아웃한다. */
export async function logout() {
  let revoked: string | undefined
  // 로그아웃 요청 중에 토큰이 재발급됐으면 새 토큰도 폐기한다.
  while (session?.refreshToken && session.refreshToken !== revoked) {
    revoked = session.refreshToken
    await api('/api/v1/auth/logout', { method: 'POST', body: { refreshToken: revoked } }).catch(() => {})
  }
  setSession(null)
}
