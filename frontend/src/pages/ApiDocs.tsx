import { type FormEvent, lazy, Suspense, useEffect, useMemo, useRef, useState } from 'react'
import { api, freshToken, getSession, publicApi, roleOf, trialMemberToken } from '../api/client'
import { type Endpoint, forSwagger, type OpenApi, parse } from '../api/openapi'
import type { Account, Tokens } from '../api/types'
import AdminTitle from '../components/AdminTitle'
import Split, { reveal, splitItem } from '../components/Split'
import type { SwaggerHandle } from '../components/SwaggerUi'
import { Alert, Field, input, Loading, secondary } from '../components/ui'
import { time } from '../format'
import { useTrial } from '../session'
import { useLoad } from '../useLoad'

const SwaggerUi = lazy(() => import('../components/SwaggerUi'))

const METHOD_COLOR: Record<string, string> = { GET: 'text-sea', POST: 'text-[#b04409]' }

/** 실행할 때 쓰는 테스트 회원. 토큰은 이 화면에만 두고 저장하지 않는다. */
interface TestMember {
  email: string
  token: string
  accounts: string[]
}

/** auto는 관리자 API면 관리자, 나머지는 테스트 회원으로 실행한다. */
type Caller = 'auto' | 'member' | 'admin' | 'none'

const accountsOf = async (token: string) =>
  (await publicApi<{ accounts: Account[] }>('/api/v1/accounts', {}, token)).accounts.map((a) => a.accountNo)

export default function ApiDocs() {
  const { data, error, reload } = useLoad(
    async () => {
      const doc = await api<OpenApi>('/v3/api-docs')
      return { doc, endpoints: parse(doc), at: new Date().toISOString() }
    },
    [],
  )
  const [query, setQuery] = useState('')
  const [picked, setPicked] = useState<string>()
  const [member, setMember] = useState<TestMember>()
  const [caller, setCaller] = useState<Caller>('auto')
  const detail = useRef<HTMLElement>(null)
  const swagger = useRef<SwaggerHandle>(null)
  const trial = !!useTrial()

  const doc = data?.doc
  const accounts = member?.accounts
  const spec = useMemo(() => doc && forSwagger(doc, location.origin, accounts), [doc, accounts])

  const word = query.trim().toLowerCase()
  const found = (data?.endpoints ?? []).filter((e) => `${e.name} ${e.method} ${e.path}`.toLowerCase().includes(word))
  const groups = [...new Set(found.map((e) => e.group))]

  function pick(endpoint: Endpoint) {
    setPicked(endpoint.id)
    reveal(detail.current)
    swagger.current?.open(endpoint)
  }

  async function tokenFor(path: string) {
    if (caller === 'none') return undefined
    const admin = caller === 'admin' || (caller === 'auto' && path.startsWith('/api/v1/admin/'))
    return admin ? freshToken() : member?.token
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
      {!spec && (
        <main className="mx-auto w-full max-w-290 px-6 pt-8 pb-14">
          {error ? <Alert onRetry={reload}>{error}</Alert> : <Loading />}
        </main>
      )}
      {spec && (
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
                      aria-current={e.id === picked}
                      onClick={() => pick(e)}
                      className={`${splitItem} grid grid-cols-[54px_minmax(0,1fr)] items-baseline gap-x-2`}
                    >
                      <span className={`text-[13px] font-bold ${e.id === picked ? '' : (METHOD_COLOR[e.method] ?? '')}`}>{e.method}</span>
                      <span className="font-medium">{e.name}</span>
                      <span className={`col-start-2 text-[13px] leading-snug wrap-anywhere ${e.id === picked ? 'text-foam' : 'text-mute'}`}>{e.path.replace('/api/v1', '')}</span>
                    </button>
                  </li>
                ))}
              </ul>
            </section>
          ))}
          detailLabel="API 문서와 실행"
          detailRef={detail}
        >
          {error && <Alert onRetry={reload}>{error}</Alert>}
          <section className="grid gap-x-5 gap-y-1 border-t-2 border-ink pt-4 sm:grid-cols-[minmax(0,130px)_minmax(0,1fr)]">
            <label htmlFor="caller" className="pt-2.5 font-semibold">실행할 계정</label>
            <div className="flex min-w-0 flex-col gap-3">
              <select id="caller" value={caller} onChange={(e) => setCaller(e.target.value as Caller)} className={`${input} !h-11.5 !text-base`}>
                <option value="auto">자동 (관리자 API는 관리자, 나머지는 테스트 회원)</option>
                <option value="member">테스트 회원{member ? ` (${member.email})` : ''}</option>
                <option value="admin">관리자 ({getSession()?.email}{trial && ', 보기만'})</option>
                <option value="none">로그인 안 함</option>
              </select>
              {(caller === 'auto' || caller === 'member') &&
                (member ? (
                  <div className="flex flex-wrap items-center gap-x-4 text-[15px]">
                    <p role="status">{member.email}으로 실행합니다. 계좌번호도 이 회원의 것으로 채웠습니다.</p>
                    {!trial && (
                      <button type="button" onClick={() => setMember(undefined)} className="min-h-11 font-semibold text-sea">
                        다른 회원으로 바꾸기
                      </button>
                    )}
                  </div>
                ) : trial ? (
                  <TrialMember onLogin={setMember} />
                ) : (
                  <MemberLogin onLogin={setMember} />
                ))}
              <p className="text-sm text-mute">
                GET이 아닌 API를 실행하면 실제로 데이터가 바뀝니다. 가맹점 API는 Authorize의 merchantKey에 비밀 키를 넣어야 실행됩니다.
              </p>
            </div>
          </section>
          <Suspense fallback={<Loading />}>
            <SwaggerUi ref={swagger} spec={spec} accounts={accounts} tokenFor={tokenFor} />
          </Suspense>
        </Split>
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
      <div className="grid gap-3 sm:grid-cols-2">
        <Field id="test-email" label="테스트 회원 이메일" type="email" autoComplete="off" required value={form.email} onChange={(e) => edit({ email: e.target.value })} />
        <Field id="test-password" label="비밀번호" type="password" autoComplete="new-password" required value={form.password} onChange={(e) => edit({ password: e.target.value })} />
      </div>
      {filled && <p className="text-sm text-mute">예시 계정을 넣어 두었습니다. 다른 계정으로 바꿔 써도 됩니다.</p>}
      {state.error && <Alert>{state.error}</Alert>}
      <button type="submit" disabled={state.busy} className={`${secondary} self-start`}>
        {state.busy ? '로그인하는 중' : '테스트 회원 로그인'}
      </button>
    </form>
  )
}
