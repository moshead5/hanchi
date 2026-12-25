import { type FormEvent, useEffect, useRef, useState } from 'react'
import { api, authorized, getSession, publicApi, rawRequest, roleOf, trialMemberToken } from '../api/client'
import { buildRequest, type Endpoint, type OpenApi, parse, type Permission } from '../api/openapi'
import type { Account, Tokens } from '../api/types'
import AdminTitle from '../components/AdminTitle'
import Split, { reveal, splitItem } from '../components/Split'
import { Alert, Field, input, Loading, primary, secondary } from '../components/ui'
import { time } from '../format'
import { useTrial } from '../session'
import { useLoad } from '../useLoad'

const METHOD_COLOR: Record<string, string> = { GET: 'text-sea', POST: 'text-[#b04409]' }
const PERMISSION: Record<Permission, string> = {
  PUBLIC: '누구나',
  MEMBER: '로그인한 회원',
  ADMIN: '관리자만',
  MERCHANT: '비밀 키를 받은 가맹점 서버',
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
    reveal(detail.current)
  }

  return (
    <>
      <AdminTitle title="API 문서" about="서버 코드에서 자동으로 만든 문서입니다. API를 고치고 서버를 다시 켜면 여기도 바뀝니다.">
        <div className="flex flex-wrap items-center gap-x-4 gap-y-2.5">
          {data && <span role="status" className="text-[15px]">{time(data.at)}에 불러옴</span>}
          <button type="button" onClick={reload} className={secondary}>
            다시 불러오기
          </button>
        </div>
      </AdminTitle>
      {!selected && (
        <main className="mx-auto w-full max-w-290 px-6 pt-8 pb-14">
          {error ? <Alert onRetry={reload}>{error}</Alert> : <Loading />}
        </main>
      )}
      {selected && (
        <Split
          listLabel="API 목록"
          top={
            <>
              <Field id="q" type="search" label="이름이나 경로로 찾기" placeholder="예: 송금, /transfers" value={query} onChange={(e) => setQuery(e.target.value)} />
              <p role="status" className="mt-2 mb-3.5 text-sm text-mute">
                {found.length ? `${word ? '찾은 API' : 'API'} ${found.length}개` : '맞는 API가 없습니다. 다른 이름으로 찾아보세요.'}
              </p>
            </>
          }
          list={groups.map((group) => (
            <section key={group} className="mb-5.5">
              <h2 className="border-t-2 border-ink pt-3 pb-2 font-semibold">{group}</h2>
              <ul>
                {found.filter((e) => e.group === group).map((e) => (
                  <li key={e.id} className="border-t border-reef">
                    <button
                      type="button"
                      aria-current={e === selected}
                      onClick={() => pick(e.id)}
                      className={`${splitItem} grid grid-cols-[54px_minmax(0,1fr)] items-baseline gap-x-2`}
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
          detailLabel="API 상세"
          detailRef={detail}
        >
          {error && <Alert onRetry={reload}>{error}</Alert>}
          <div className="border-t-2 border-ink pt-4.5">
            <h2 className="text-[28px] leading-snug font-bold">{selected.name}</h2>
            <p className="mt-2 font-mono text-[17px] wrap-anywhere">
              <strong className={METHOD_COLOR[selected.method]}>{selected.method}</strong> {selected.path}
            </p>
            <p className="mt-3 max-w-[62ch]">{selected.description}</p>
            <p className="mt-1.5 text-[15px] text-mute">쓸 수 있는 사람: {PERMISSION[selected.permission]}</p>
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
        </Split>
      )}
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

const accountsOf = async (token: string) =>
  (await publicApi<{ accounts: Account[] }>('/api/v1/accounts', {}, token)).accounts.map((a) => a.accountNo)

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
  const trial = !!useTrial()
  // 가맹점은 로그인하지 않고 비밀 키로 부른다.
  const [merchantKey, setMerchantKey] = useState('')
  const byMerchant = endpoint.permission === 'MERCHANT'
  const needsAuth = endpoint.permission !== 'PUBLIC' && !byMerchant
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
          : await rawRequest(
              path,
              options,
              byMerchant ? merchantKey.trim() : needsAuth && caller === 'member' ? member?.token : undefined,
            )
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
        body: json ? JSON.stringify(json, null, 2) : text || '돌아온 내용이 없습니다.',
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
        <h3 className={heading}>보낼 값</h3>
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
        {byMerchant && (
          <div className={row}>
            <label htmlFor="merchant-key" className="pt-2.5 font-semibold">가맹점 비밀 키</label>
            <div className="min-w-0">
              <input
                id="merchant-key"
                type="password"
                autoComplete="off"
                value={merchantKey}
                onChange={(e) => setMerchantKey(e.target.value)}
                aria-describedby="merchant-key-hint"
                className={`${input} !h-11.5 !text-base`}
              />
              <p id="merchant-key-hint" className="mt-1 text-sm text-mute">가맹점을 등록할 때 받은 키입니다. 저장하지 않습니다.</p>
            </div>
          </div>
        )}
        {needsAuth && (
          <div className={row}>
            <label htmlFor="caller" className="pt-2.5 font-semibold">실행할 계정</label>
            <div className="flex min-w-0 flex-col gap-3">
              <select id="caller" value={caller} onChange={(e) => setCaller(e.target.value as Caller)} className={`${input} !h-11.5 !text-base`}>
                <option value="member">테스트 회원{member ? ` (${member.email})` : ''}</option>
                <option value="admin">관리자 ({getSession()?.email}{trial && ', 보기만'})</option>
                <option value="none">로그인 안 함</option>
              </select>
              {caller === 'member' &&
                (member ? (
                  !trial && <button type="button" onClick={() => setMember(undefined)} className="min-h-11 self-start font-semibold text-sea">
                    다른 회원으로 바꾸기
                  </button>
                ) : trial ? (
                  <TrialMember onLogin={connect} />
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
              새 중복 방지 키 만들기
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
                <span className="text-sm text-foam">서버가 보낸 결과, {outcome.ms}ms</span>
              </div>
              {outcome.replayed && <p className="mt-2 font-mono text-sm wrap-anywhere">Idempotency-Replayed: true</p>}
              <pre tabIndex={0} aria-label="실행 결과" className={`${code} mt-2.5`}>{outcome.body}</pre>
            </div>
          )}
        </div>
      </section>
      {!outcome && (
        <section>
          <h3 className={heading}>성공했을 때 결과 예시, {endpoint.success.status}</h3>
          <pre tabIndex={0} aria-label="성공했을 때 결과 예시" className={`${code} bg-mist px-5 py-4.5`}>
            {endpoint.success.example || '돌아온 내용이 없습니다.'}
          </pre>
        </section>
      )}
    </>
  )
}

/** 체험 관리자에게는 테스트 회원의 비밀번호를 주지 않으므로, 체험 회원의 토큰을 받아 실행한다. */
function TrialMember({ onLogin }: { onLogin: (member: TestMember) => void }) {
  const [state, setState] = useState({ busy: false, error: '' })
  async function start() {
    setState({ busy: true, error: '' })
    try {
      const token = await trialMemberToken()
      onLogin({ email: '체험 회원', token, accounts: await accountsOf(token) })
    } catch (e) {
      setState({ busy: false, error: (e as Error).message })
    }
  }
  return (
    <div className="flex flex-col items-start gap-3 bg-mist p-4">
      <p className="text-sm text-mute">조회, 충전, 송금만 실행됩니다. 나머지는 서버가 거절합니다.</p>
      {state.error && <Alert>{state.error}</Alert>}
      <button type="button" onClick={start} disabled={state.busy} className={secondary}>
        {state.busy ? '준비하는 중' : '체험 회원으로 실행하기'}
      </button>
    </div>
  )
}

function MemberLogin({ onLogin }: { onLogin: (member: TestMember) => void }) {
  const [form, setForm] = useState({ email: '', password: '' })
  const [state, setState] = useState({ busy: false, error: '' })
  const [filled, setFilled] = useState(false)
  const touched = useRef(false)

  // 예시 계정을 미리 넣는다. 받는 사이에 직접 입력했으면 덮어쓰지 않고, 못 받으면 빈칸으로 둔다.
  useEffect(() => {
    let ignore = false
    api<{ email: string; password: string } | undefined>('/api/v1/admin/demo-member')
      .then((demo) => {
        if (ignore || touched.current || !demo) return
        setForm(demo)
        setFilled(true)
      })
      .catch(() => {})
    return () => {
      ignore = true
    }
  }, [])

  function edit(change: Partial<typeof form>) {
    touched.current = true
    setFilled(false)
    setForm((old) => ({ ...old, ...change }))
  }

  async function submit(event: FormEvent) {
    event.preventDefault()
    setState({ busy: true, error: '' })
    try {
      const { accessToken, refreshToken } = await publicApi<Tokens>('/api/v1/auth/login', { method: 'POST', body: form })
      if (roleOf(accessToken) === 'ADMIN') {
        await publicApi('/api/v1/auth/logout', { method: 'POST', body: { refreshToken } }, accessToken).catch(() => {})
        edit({ email: '', password: '' })
        setState({
          busy: false,
          error: '관리자 계정입니다. 여기에는 일반 회원으로 로그인하세요. 관리자로 실행하려면 위의 "실행할 계정"에서 관리자를 고르세요.',
        })
        return
      }
      onLogin({ email: form.email, token: accessToken, accounts: await accountsOf(accessToken) })
    } catch (e) {
      setState({ busy: false, error: (e as Error).message })
    }
  }

  return (
    <form onSubmit={submit} className="flex flex-col gap-3 bg-mist p-4">
      <Field id="test-email" label="테스트 회원 이메일" type="email" autoComplete="off" required value={form.email} onChange={(e) => edit({ email: e.target.value })} />
      <Field id="test-password" label="비밀번호" type="password" autoComplete="new-password" required value={form.password} onChange={(e) => edit({ password: e.target.value })} />
      {filled && <p className="text-sm text-mute">예시 계정을 넣어 두었습니다. 다른 계정으로 바꿔 써도 됩니다.</p>}
      {state.error && <Alert>{state.error}</Alert>}
      <button type="submit" disabled={state.busy} className={`${secondary} self-start`}>
        {state.busy ? '로그인하는 중' : '테스트 회원 로그인'}
      </button>
    </form>
  )
}
