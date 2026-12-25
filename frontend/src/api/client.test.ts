import { beforeEach, describe, expect, it, vi } from 'vitest'

const store = new Map<string, string>()
vi.stubGlobal('sessionStorage', {
  getItem: (k: string) => store.get(k) ?? null,
  setItem: (k: string, v: string) => store.set(k, v),
  removeItem: (k: string) => store.delete(k),
})
const { api, ApiError, changePassword, freshToken, getSession, logout, setSession, startTrial } = await import('./client')

const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status })
const tokenOf = (init?: RequestInit) => (init?.headers as Record<string, string>).Authorization

let refreshCalls: number
function server(handle: (path: string, init?: RequestInit) => Response | Promise<Response>) {
  vi.stubGlobal('fetch', async (path: string, init?: RequestInit) => {
    if (path === '/api/v1/auth/refresh') refreshCalls++
    return handle(path, init)
  })
}

beforeEach(() => {
  refreshCalls = 0
  setSession({ email: 'a@example.com', role: 'MEMBER', accessToken: 'old', refreshToken: 'r1' })
})

describe('api', () => {
  it('동시에 401을 받아도 토큰은 한 번만 재발급한다', async () => {
    server((path, init) => {
      if (path === '/api/v1/auth/refresh') return json(200, { accessToken: 'new', refreshToken: 'r2', expiresIn: 900 })
      return tokenOf(init) === 'Bearer new' ? json(200, { ok: true }) : json(401, { code: 'UNAUTHORIZED' })
    })
    const results = await Promise.all([api('/a'), api('/b'), api('/c')])
    expect(results).toEqual([{ ok: true }, { ok: true }, { ok: true }])
    expect(refreshCalls).toBe(1)
    expect(getSession()?.refreshToken).toBe('r2')
  })

  it('재발급 뒤 다시 보낼 때 같은 멱등키를 쓴다', async () => {
    const keys: string[] = []
    server((path, init) => {
      if (path === '/api/v1/auth/refresh') return json(200, { accessToken: 'new', refreshToken: 'r2', expiresIn: 900 })
      keys.push((init?.headers as Record<string, string>)['Idempotency-Key']!)
      return tokenOf(init) === 'Bearer new' ? json(201, {}) : json(401, {})
    })
    await api('/api/v1/transfers', { method: 'POST', body: {}, headers: { 'Idempotency-Key': 'k1' } })
    expect(keys).toEqual(['k1', 'k1'])
  })

  it('재발급이 거절되면 로그아웃한다', async () => {
    server(() => json(401, { code: 'TOKEN_INVALID', message: '다시 로그인해 주세요.' }))
    await expect(api('/a')).rejects.toBeInstanceOf(ApiError)
    expect(getSession()).toBeNull()
  })

  it('재발급 중 서버 오류가 나면 로그인을 유지한다', async () => {
    server((path) => (path === '/api/v1/auth/refresh' ? json(503, {}) : json(401, {})))
    await expect(api('/a')).rejects.toMatchObject({ status: 503 })
    expect(getSession()?.refreshToken).toBe('r1')
  })

  it('연결이 끊기면 처리 여부를 알 수 없는 오류로 알린다', async () => {
    server(() => {
      throw new TypeError('network')
    })
    await expect(api('/a')).rejects.toMatchObject({ code: 'NETWORK', uncertain: true })
  })

  it('서버가 응답하지 않아도 로그아웃된다', async () => {
    server(() => {
      throw new TypeError('network')
    })
    await logout()
    expect(getSession()).toBeNull()
  })

  it('로그아웃 중에 재발급된 토큰도 폐기한다', async () => {
    const revoked: string[] = []
    server((path, init) => {
      if (path === '/api/v1/auth/refresh') return json(200, { accessToken: 'new', refreshToken: 'r2', expiresIn: 900 })
      if (tokenOf(init) !== 'Bearer new') return json(401, {})
      revoked.push(JSON.parse(String(init?.body)).refreshToken)
      return new Response(null, { status: 204 })
    })
    await logout()
    expect(revoked).toContain('r2')
    expect(getSession()).toBeNull()
  })

  it('비밀번호를 바꾸면 함께 받은 새 토큰으로 로그인을 이어 간다', async () => {
    server(() => json(200, { accessToken: 'new', refreshToken: 'r2', expiresIn: 900 }))
    await changePassword('old-password', 'new-password')
    expect(getSession()).toEqual({ email: 'a@example.com', role: 'MEMBER', accessToken: 'new', refreshToken: 'r2' })
  })
})

describe('체험', () => {
  const token = (role: string) => `h.${btoa(JSON.stringify({ role }))}.s`

  it('관리자 체험은 관리자 화면으로 들어가고, 재발급 토큰을 갖지 않는다', async () => {
    server((path, init) => {
      expect(path).toBe('/api/v1/auth/trial')
      expect(JSON.parse(init!.body as string)).toEqual({ role: 'ADMIN' })
      return json(200, { accessToken: token('TRIAL_ADMIN'), expiresIn: 3600, receiverAccountNo: '1' })
    })
    await startTrial('ADMIN')
    expect(getSession()).toMatchObject({ role: 'ADMIN', trial: { receiver: '1' } })
    expect(getSession()?.refreshToken).toBeUndefined()
  })

  it('시간이 끝나면 재발급을 요청하지 않고 로그인 화면으로 돌아간다', async () => {
    setSession({ email: '체험', role: 'MEMBER', accessToken: token('TRIAL_MEMBER'), trial: { receiver: null } })
    server(() => json(401, { code: 'UNAUTHORIZED' }))
    await expect(api('/a')).rejects.toMatchObject({ status: 401 })
    expect(refreshCalls).toBe(0)
    expect(getSession()).toBeNull()
  })

  it('끝낼 때 서버에 로그아웃을 요청하지 않는다', async () => {
    setSession({ email: '체험', role: 'MEMBER', accessToken: token('TRIAL_MEMBER'), trial: { receiver: null } })
    const paths: string[] = []
    server((path) => {
      paths.push(path)
      return json(204, undefined)
    })
    await logout()
    expect(paths).toEqual([])
    expect(getSession()).toBeNull()
  })
})

describe('freshToken', () => {
  const token = (secondsLeft: number) => `h.${btoa(JSON.stringify({ role: 'ADMIN', exp: Date.now() / 1000 + secondsLeft }))}.s`

  it('곧 만료되면 재발급받은 토큰을 주고, 넉넉하면 그대로 준다', async () => {
    const next = token(900)
    server(() => json(200, { accessToken: next, refreshToken: 'r2', expiresIn: 900 }))
    setSession({ email: 'a@example.com', role: 'ADMIN', accessToken: token(10), refreshToken: 'r1' })
    expect(await freshToken()).toBe(next)
    expect(await freshToken()).toBe(next)
    expect(refreshCalls).toBe(1)
  })
})
