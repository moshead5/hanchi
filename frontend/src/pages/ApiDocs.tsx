import { type FormEvent, useRef, useState } from 'react'
import { api, authorized, publicApi, rawRequest } from '../api/client'
import { buildRequest, type Endpoint, type OpenApi, parse, type Permission } from '../api/openapi'
import type { Account, Tokens } from '../api/types'
import Sea from '../components/Sea'
import { Alert, Field, input, Loading, primary, secondary } from '../components/ui'
import { time } from '../format'
import { useLoad } from '../useLoad'

const METHOD_COLOR: Record<string, string> = { GET: 'text-sea', POST: 'text-[#b04409]' }
const PERMISSION: Record<Permission, string> = {
  PUBLIC: '로그인 없이 사용',
  MEMBER: '로그인한 회원',
  ADMIN: '관리자만',
}
const heading = 'mb-1.5 text-[17px] font-semibold'

/** 실행할 때 쓰는 테스트 회원. 토큰은 이 화면에만 두고 저장하지 않는다. */
interface TestMember {
  email: string
  token: string
  accounts: string[]
}

export default function ApiDocs() {
  const { data, error, reload } = useLoad(
    async () => ({ endpoints: parse(await api<OpenApi>('/v3/api-docs')), at: new Date().toISOString() }),
    [],
  )
  const [query, setQuery] = useState('')
  const [picked, setPicked] = useState<string>()
  const [member, setMember] = useState<TestMember>()
  const detail = useRef<HTMLElement>(null)

  const word = query.trim().toLowerCase()
  const endpoints = data?.endpoints ?? []
  const found = endpoints.filter((e) => `${e.name} ${e.method} ${e.path}`.toLowerCase().includes(word))
  const groups = [...new Set(found.map((e) => e.group))]
  const selected =
    endpoints.find((e) => e.id === picked) ?? endpoints.find((e) => e.path.endsWith('/transfers')) ?? endpoints[0]

  function pick(id: string) {
    setPicked(id)
    // 상세가 위로 지나갔거나, 좁은 화면이라 목록 아래에 있으면 고른 API가 보이게 옮긴다.
    const top = detail.current?.getBoundingClientRect().top ?? 0
    if (top < 0 || window.matchMedia('(max-width: 1023px)').matches) detail.current?.scrollIntoView({ block: 'start' })
  }

  return (
    <>
      <Sea waves={56}>
        <div className="relative mx-auto flex max-w-290 flex-wrap items-end justify-between gap-x-8 gap-y-5 px-6 pt-7.5 pb-11">
          <div className="min-w-0 flex-[1_1_420px]">
            <h1 className="text-[34px] leading-tight font-bold">API 문서</h1>
            <p className="mt-2 text-foam">서버 코드에서 자동으로 만든 문서입니다. API를 고치고 서버를 다시 켜면 여기도 바뀝니다.</p>
          </div>
          <div className="flex flex-wrap items-center gap-x-4 gap-y-2.5">
            {data && <span role="status" className="text-[15px]">{time(data.at)}에 불러옴</span>}
            <button type="button" onClick={reload} className={secondary}>
              다시 불러오기
            </button>
          </div>
        </div>
      </Sea>
      <main className="mx-auto grid w-full max-w-290 grow grid-rows-[auto_1fr] gap-x-10 px-6 lg:grid-cols-[364px_minmax(0,1fr)]">
        {error && <div className="pt-8 lg:col-span-2"><Alert onRetry={reload}>{error}</Alert></div>}
        {!data && !error && <Loading />}
        {data && (
          // 목록은 화면 왼쪽 끝까지 바탕을 깔아, 흰 바탕인 상세·실행 영역과 나눈다.
          <div className="relative min-w-0 bg-mist max-lg:-mx-6 max-lg:px-6 lg:row-span-2 lg:pr-3 lg:before:absolute lg:before:inset-y-0 lg:before:right-full lg:before:w-screen lg:before:bg-mist">
            <div className="flex flex-col pt-8 max-lg:pb-8 lg:sticky lg:top-0 lg:h-dvh">
              <div className="lg:pr-3">
                <Field id="q" type="search" label="이름이나 경로로 찾기" placeholder="예: 송금, /transfers" value={query} onChange={(e) => setQuery(e.target.value)} />
                <p role="status" className="mt-2 mb-3.5 text-sm text-mute">
                  {found.length ? `${word ? '찾은 API' : 'API'} ${found.length}개` : '맞는 API가 없습니다. 다른 이름으로 찾아보세요.'}
                </p>
              </div>
              <nav aria-label="API 목록" className="min-h-0 overflow-y-auto lg:pr-3 lg:pb-3 lg:[scrollbar-width:thin] max-lg:max-h-80 max-lg:border-b max-lg:border-reef">
                {groups.map((group) => (
                  <section key={group} className="mb-5.5">
                    <h2 className="border-t-2 border-ink pt-3 pb-2 font-semibold">{group}</h2>
                    <ul>
                      {found.filter((e) => e.group === group).map((e) => (
                        <li key={e.id} className="border-t border-reef">
                          <button
                            type="button"
                            aria-current={e === selected}
                            onClick={() => pick(e.id)}
                            className="grid min-h-13.5 w-full grid-cols-[54px_minmax(0,1fr)] items-baseline gap-x-2 px-2.5 py-1.5 text-left -outline-offset-3 hover:bg-white/60 aria-[current=true]:bg-sea aria-[current=true]:text-white"
                          >
                            <span className={`text-[13px] font-bold ${e === selected ? '' : (METHOD_COLOR[e.method] ?? '')}`}>{e.method}</span>
                            <span className="font-medium">{e.name}</span>
                            <span className={`col-start-2 text-[13px] leading-snug wrap-anywhere ${e === selected ? 'text-foam' : 'text-mute'}`}>{e.path.replace('/api/v1', '')}</span>
                          </button>
                        </li>
                      ))}
                    </ul>
                  </section>
                ))}
              </nav>
            </div>
          </div>
        )}
        {selected && (
          <article ref={detail} aria-label="API 상세" className="flex min-w-0 flex-col gap-8 pt-8 pb-14">
            <div className="border-t-2 border-ink pt-4.5">
              <h2 className="text-[28px] leading-snug font-bold">{selected.name}</h2>
              <p className="mt-2 font-mono text-[17px] wrap-anywhere">
                <strong className={METHOD_COLOR[selected.method]}>{selected.method}</strong> {selected.path}
              </p>
              <p className="mt-3 max-w-[62ch]">{selected.description}</p>
              <p className="mt-1.5 text-[15px] text-mute">권한: {PERMISSION[selected.permission]}</p>
            </div>
            <Runner key={selected.id} endpoint={selected} member={member} setMember={setMember} />
            <section>
              <h3 className={heading}>오류</h3>
              <dl className="text-[15px]">
                {selected.errors.map((e) => (
                  <div key={e.code} className="grid gap-x-4 gap-y-0.5 border-t border-line py-2.5 sm:grid-cols-2">
                    <dt className="font-semibold wrap-anywhere">
                      <span className="text-coral">{e.status}</span> <span className="text-sm">{e.code}</span>
                    </dt>
                    <dd className="text-mute">{e.meaning}</dd>
                  </div>
                ))}
              </dl>
            </section>
          </article>
        )}
      </main>
    </>
  )
}

const KEY = 'Idempotency-Key'
const MY_ACCOUNT = ['accountNo', 'fromAccountNo']

interface Outcome {
  status: number
  code?: string
  replayed: boolean
  ms: number
  body: string
}

type Caller = 'member' | 'admin' | 'none'

interface RunnerProps {
  endpoint: Endpoint
  member?: TestMember
  setMember: (member?: TestMember) => void
}

function Runner({ endpoint, member, setMember }: RunnerProps) {
  const [values, setValues] = useState<Record<string, string>>(() =>
    Object.fromEntries(
      endpoint.params.map((p) => {
        if (p.name === KEY) return [p.name, crypto.randomUUID()]
        if (p.name === 'toAccountNo' && member?.accounts[1]) return [p.name, member.accounts[1]]
        if (MY_ACCOUNT.includes(p.name) && member?.accounts[0]) return [p.name, member.accounts[0]]
        return [p.name, p.initial]
      }),
    ),
  )
  const [caller, setCaller] = useState<Caller>(endpoint.permission === 'ADMIN' ? 'admin' : 'member')
  const [outcome, setOutcome] = useState<Outcome>()
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const needsAuth = endpoint.permission !== 'PUBLIC'
  const needsLogin = needsAuth && caller === 'member' && !member

  const set = (name: string, value: string) => setValues((old) => ({ ...old, [name]: value }))

  function connect(next: TestMember) {
    setMember(next)
    const [first, second] = next.accounts
    setValues((old) => ({
      ...old,
      ...Object.fromEntries(MY_ACCOUNT.filter((n) => n in old && first).map((n) => [n, first!])),
      ...('toAccountNo' in old && second ? { toAccountNo: second } : {}),
    }))
  }

  async function run(event: FormEvent) {
    event.preventDefault()
    setBusy(true)
    setError('')
    setOutcome(undefined)
    const { path, options } = buildRequest(endpoint, values)
    const started = performance.now()
    try {
      const response =
        needsAuth && caller === 'admin'
          ? await authorized(path, options)
          : await rawRequest(path, options, needsAuth && caller === 'member' ? member?.token : undefined)
      const text = await response.text()
      const ms = Math.round(performance.now() - started)
      let json
      try {
        json = text ? JSON.parse(text) : undefined
      } catch {
        json = undefined
      }
      setOutcome({
        status: response.status,
        code: response.ok ? undefined : json?.code,
        replayed: response.headers.get('Idempotency-Replayed') === 'true',
        ms,
        body: json ? JSON.stringify(json, null, 2) : text || '본문이 없습니다.',
      })
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }

  const row = 'grid gap-x-5 gap-y-1 border-t border-line py-3 sm:grid-cols-[minmax(0,220px)_minmax(0,1fr)]'
  const code = 'overflow-x-auto font-mono text-sm leading-relaxed'
  const ok = outcome && outcome.status < 400
  return (
    <>
      <section>
        <h3 className={heading}>요청</h3>
        <form onSubmit={run} id="run">
          {endpoint.params.map((p) => (
            <div key={p.name} className={row}>
              <label htmlFor={`p-${p.name}`} className="min-w-0 pt-0.5">
                <span className="block font-semibold wrap-anywhere">{p.name}</span>
                <span className="block text-sm text-mute">
                  {p.in}, {p.type}, {p.required ? '필수' : '선택'}
                </span>
              </label>
              <div className="min-w-0">
                <input
                  id={`p-${p.name}`}
                  type={p.name === 'password' ? 'password' : 'text'}
                  autoComplete="off"
                  value={values[p.name]}
                  onChange={(e) => set(p.name, e.target.value)}
                  aria-describedby={`p-${p.name}-hint`}
                  className={`${input} !h-11.5 !text-base`}
                />
                <p id={`p-${p.name}-hint`} className="mt-1 text-sm text-mute">{p.description}</p>
              </div>
            </div>
          ))}
          {endpoint.params.length === 0 && <p className="border-t border-line py-3 text-mute">보낼 값이 없습니다.</p>}
        </form>
        {needsAuth && (
          <div className={row}>
            <label htmlFor="caller" className="pt-2.5 font-semibold">실행할 계정</label>
            <div className="flex min-w-0 flex-col gap-3">
              <select id="caller" value={caller} onChange={(e) => setCaller(e.target.value as Caller)} className={`${input} !h-11.5 !text-base`}>
                <option value="member">테스트 회원{member ? ` (${member.email})` : ''}</option>
                <option value="admin">관리자 (지금 로그인한 계정)</option>
                <option value="none">로그인 안 함</option>
              </select>
              {caller === 'member' &&
                (member ? (
                  <button type="button" onClick={() => setMember(undefined)} className="min-h-11 self-start font-semibold text-sea">
                    다른 회원으로 바꾸기
                  </button>
                ) : (
                  <MemberLogin onLogin={connect} />
                ))}
            </div>
          </div>
        )}
        <div className="flex flex-wrap items-center gap-x-4 gap-y-2.5 border-t border-line pt-4">
          <button type="submit" form="run" disabled={busy || needsLogin} className={`${primary} min-w-32`}>
            {busy ? '실행 중' : '실행'}
          </button>
          {KEY in values && (
            <button type="button" onClick={() => set(KEY, crypto.randomUUID())} className={secondary}>
              새 멱등키 만들기
            </button>
          )}
          <p className="flex-[1_1_200px] text-sm text-mute">
            {needsLogin
              ? '테스트 회원으로 로그인하면 실행할 수 있습니다.'
              : endpoint.method === 'GET'
                ? '조회만 하므로 데이터가 바뀌지 않습니다.'
                : '실제로 데이터가 바뀝니다. 테스트 계정으로만 실행하세요.'}
          </p>
        </div>
        <div role="status" className="mt-5">
          {error && <Alert>{error}</Alert>}
          {outcome && (
            <div className="rise bg-deep px-5 py-4 text-white">
              <div className="flex flex-wrap items-baseline justify-between gap-x-4">
                <strong className={`text-xl font-bold wrap-anywhere ${ok ? '' : 'text-peach'}`}>
                  {outcome.status} {ok ? '성공' : (outcome.code ?? '실패')}
                </strong>
                <span className="text-sm text-foam">서버 응답, {outcome.ms}ms</span>
              </div>
              {outcome.replayed && <p className="mt-2 font-mono text-sm wrap-anywhere">Idempotency-Replayed: true</p>}
              <pre tabIndex={0} aria-label="실행 결과" className={`${code} mt-2.5`}>{outcome.body}</pre>
            </div>
          )}
        </div>
      </section>
      {!outcome && (
        <section>
          <h3 className={heading}>성공 응답 예시, {endpoint.success.status}</h3>
          <pre tabIndex={0} aria-label="성공 응답 예시" className={`${code} bg-mist px-5 py-4.5`}>
            {endpoint.success.example || '본문이 없습니다.'}
          </pre>
        </section>
      )}
    </>
  )
}

function MemberLogin({ onLogin }: { onLogin: (member: TestMember) => void }) {
  const [form, setForm] = useState({ email: '', password: '' })
  const [state, setState] = useState({ busy: false, error: '' })

  async function submit(event: FormEvent) {
    event.preventDefault()
    setState({ busy: true, error: '' })
    try {
      const { accessToken } = await publicApi<Tokens>('/api/v1/auth/login', { method: 'POST', body: form })
      const { accounts } = await publicApi<{ accounts: Account[] }>('/api/v1/accounts', {}, accessToken)
      onLogin({ email: form.email, token: accessToken, accounts: accounts.map((a) => a.accountNo) })
    } catch (e) {
      setState({ busy: false, error: (e as Error).message })
    }
  }

  return (
    <form onSubmit={submit} className="flex flex-col gap-3 bg-mist p-4">
      <Field id="test-email" label="테스트 회원 이메일" type="email" autoComplete="off" required value={form.email} onChange={(e) => setForm({ ...form, email: e.target.value })} />
      <Field id="test-password" label="비밀번호" type="password" autoComplete="off" required value={form.password} onChange={(e) => setForm({ ...form, password: e.target.value })} />
      {state.error && <Alert>{state.error}</Alert>}
      <button type="submit" disabled={state.busy} className={`${secondary} self-start`}>
        {state.busy ? '로그인하는 중' : '테스트 회원 로그인'}
      </button>
    </form>
  )
}
