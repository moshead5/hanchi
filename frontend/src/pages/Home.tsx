import { type FormEvent, useState } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../api/client'
import type { Account, AccountDetail, EntryPage } from '../api/types'
import AmountInput, { FormButtons } from '../components/AmountInput'
import BalanceChart from '../components/BalanceChart'
import { useOnArrival } from '../components/Layout'
import CardPanel from '../components/CardPanel'
import { ChargeForm, useCharge } from '../components/Charge'
import Modal from '../components/Modal'
import Ruler from '../components/Ruler'
import Sea from '../components/Sea'
import Squid from '../components/Squid'
import { Alert, Field, Loading, secondary } from '../components/ui'
import { accountNo, day, describe, shortWon, time, won } from '../format'
import { useAccounts } from '../useAccounts'
import { useTrial } from '../session'
import { useLoad } from '../useLoad'
import { useOpenAccount } from '../useOpenAccount'

const MAX_ACCOUNTS = 3
const MAX_DAILY_LIMIT = 10_000_000

export default function Home() {
  const { accounts, error, selected, select, reload } = useAccounts()
  if (!accounts) return <Page>{error ? <Alert onRetry={reload}>{error}</Alert> : <Loading />}</Page>
  if (!selected) return <FirstAccount onOpened={reload} />
  return (
    <AccountHome key={selected.accountNo} account={selected} accounts={accounts} select={select} onChange={reload} />
  )
}

function Page({ children }: { children: React.ReactNode }) {
  return <main className="mx-auto flex w-full max-w-290 flex-col gap-11 px-6 pt-8 pb-12">{children}</main>
}

function FirstAccount({ onOpened }: { onOpened: () => void }) {
  const { busy, error, open } = useOpenAccount(onOpened)
  return (
    <Sea waves={120} className="flex grow items-center justify-center px-6 py-16">
      <main className="relative flex flex-col items-center gap-5 text-center">
        <Squid className="w-32" />
        <h1 className="text-3xl font-bold">첫 계좌를 만들어 보세요</h1>
        <p className="text-foam">계좌를 만들고 가상 머니를 충전하면 바로 송금할 수 있습니다.</p>
        {error && <Alert>{error}</Alert>}
        <button type="button" onClick={open} disabled={busy} className={`${secondary} min-h-13 min-w-40 text-[17px]`}>
          {busy ? '만드는 중' : '계좌 만들기'}
        </button>
      </main>
    </Sea>
  )
}

interface AccountHomeProps {
  account: Account
  accounts: Account[]
  select: (accountNo: string) => void
  onChange: () => void
}

function AccountHome({ account, accounts, select, onChange }: AccountHomeProps) {
  const path = `/api/v1/accounts/${account.accountNo}`
  const { data, error, reload } = useLoad(
    () => Promise.all([api<AccountDetail>(path), api<EntryPage>(`${path}/entries?size=9`)]),
    [path],
  )
  useOnArrival(() => {
    reload()
    onChange()
  })
  const trial = !!useTrial()
  const [panel, setPanel] = useState<'charge' | 'limit'>()
  // 알림은 새 잔액과 함께 보이도록, 다시 불러온 뒤에 띄운다.
  const [notice, setNotice] = useState<{ message: string; before: typeof data }>()
  const { busy, error: openError, open } = useOpenAccount((opened) => {
    onChange()
    select(opened.accountNo)
  })

  const done = (message: string) => {
    setPanel(undefined)
    setNotice({ message, before: data })
    reload()
    onChange()
  }
  const charge = useCharge(account.accountNo, done)

  if (!data) return <Page>{error ? <Alert onRetry={reload}>{error}</Alert> : <Loading />}</Page>
  const [detail, { entries }] = data
  const used = detail.dailyLimit - detail.remainingLimit
  const frozen = detail.status === 'FROZEN'
  const link = `?account=${account.accountNo}`

  const show = (next: typeof panel) => {
    setNotice(undefined)
    if (next === 'charge') charge.reset()
    setPanel(next)
  }

  const outline = 'min-h-11 rounded-sm border border-white px-4 font-semibold text-white disabled:opacity-45'
  return (
    <>
      <Sea waves={120}>
        <div className="relative mx-auto flex max-w-290 flex-col gap-7 px-6 pt-8 pb-7.5">
          <div className="flex flex-wrap items-end justify-between gap-6">
            <div className="min-w-0">
              <h1 className="text-[17px] font-medium text-foam">내 계좌 {accountNo(account.accountNo)}</h1>
              <p className="mt-1.5 text-[clamp(40px,7vw,84px)] leading-[1.1] font-bold tracking-tight wrap-anywhere">
                {won(detail.balance)}
              </p>
            </div>
            <div className="hidden h-32 flex-1 items-center justify-center sm:flex">
              <Squid className="w-26" />
            </div>
            <div className="flex flex-wrap gap-3">
              {frozen ? (
                <p className="font-semibold text-peach">정지된 계좌라 송금, 결제, 충전을 할 수 없습니다.</p>
              ) : (
                <>
                  <Link to={`/transfer${link}`} className={`${secondary} min-h-13 min-w-32 text-[17px]`}>
                    송금
                  </Link>
                  <button
                    type="button"
                    aria-haspopup="dialog"
                    onClick={() => show('charge')}
                    className={`${outline} min-h-13 min-w-32 text-[17px]`}
                  >
                    {charge.uncertain ? '충전 확인' : '충전'}
                  </button>
                </>
              )}
            </div>
          </div>

          <div className="flex flex-col gap-2">
            <div className="flex flex-wrap justify-between gap-x-4 gap-y-1">
              <span>{detail.remainingLimit > 0 ? `오늘 ${won(used)}을 썼습니다` : '오늘 한도를 모두 썼습니다'}</span>
              <span className="font-semibold">{won(detail.remainingLimit)} 더 쓸 수 있음</span>
            </div>
            <div
              role="img"
              aria-label={`1일 한도 ${won(detail.dailyLimit)} 중 ${won(used)} 사용`}
              className="h-3 rounded-r bg-[#3b86c0]"
            >
              <div
                className="grow-x h-3 rounded-r bg-peach transition-[width] duration-500"
                style={{ width: `${(used / detail.dailyLimit) * 100}%` }}
              />
            </div>
            <Ruler height={18} className="text-[#c4e6f5]" />
            <div className="flex justify-between text-sm text-foam">
              <span>0원</span>
              <span>{shortWon(Math.floor(detail.dailyLimit / 2))}</span>
              <span>{shortWon(detail.dailyLimit)}</span>
            </div>
            <div className="flex flex-wrap items-center gap-x-4 gap-y-1">
              <span>
                1일 송금·결제 한도 <strong className="font-semibold">{won(detail.dailyLimit)}</strong>
              </span>
              <button
                type="button"
                aria-haspopup="dialog"
                disabled={trial}
                onClick={() => show('limit')}
                className={outline}
              >
                한도 바꾸기
              </button>
              <span role="status" className="text-[15px] text-[#ffd9bf]">
                {notice && notice.before !== data && notice.message}
              </span>
            </div>
          </div>
        </div>
      </Sea>

      {panel === 'charge' && (
        <Modal title="가상 머니 충전" onClose={() => setPanel(undefined)}>
          <ChargeForm charge={charge} onCancel={() => setPanel(undefined)} />
        </Modal>
      )}
      {panel === 'limit' && (
        <Modal title="1일 송금·결제 한도 바꾸기" onClose={() => setPanel(undefined)}>
          <LimitForm account={detail} onDone={done} onCancel={() => setPanel(undefined)} />
        </Modal>
      )}

      <Page>
        {error && <Alert onRetry={reload}>{error}</Alert>}
        <BalanceChart entries={entries} />
        <div className="flex flex-wrap items-start gap-x-7 gap-y-11">
          <section className="min-w-0 flex-[1.4_1_460px] border-t-2 border-ink pt-4.5">
            <div className="mb-2.5 flex items-center justify-between">
              <h2 className="text-xl font-semibold">최근 거래</h2>
              {entries.length > 0 && (
                <Link to={`/history${link}`} className="inline-flex min-h-11 items-center font-semibold text-sea">
                  전체 보기
                </Link>
              )}
            </div>
            {entries.length === 0 && (
              <p className="border-t border-line py-6 text-mute">
                아직 거래가 없습니다. 위의 충전 버튼으로 가상 머니를 넣어 보세요.
              </p>
            )}
            <ul>
              {entries.slice(0, 5).map((entry) => {
                const { who, type, signed, incoming } = describe(entry)
                return (
                  <li key={entry.entryId} className="grid grid-cols-[minmax(0,1fr)_auto] gap-x-3.5 border-t border-line py-3">
                    <span className="wrap-anywhere">
                      <strong className="font-semibold">{who}</strong> <span className="text-mute">{entry.memo}</span>
                    </span>
                    <span className={`text-right font-semibold tabular-nums ${incoming ? 'text-sea' : ''}`}>{signed}</span>
                    <span className="text-sm text-mute">
                      {day(entry.createdAt)} {time(entry.createdAt)}, {type}
                    </span>
                    <span className="text-right text-sm text-mute tabular-nums">잔액 {won(entry.balanceAfter)}</span>
                  </li>
                )
              })}
            </ul>
          </section>

          <div className="flex min-w-0 flex-[1_1_320px] flex-col gap-11">
            <CardPanel accountNo={account.accountNo} />
            <section className="flex flex-col gap-3 border-t-2 border-ink pt-4.5">
              <h2 className="text-xl font-semibold">다른 계좌</h2>
              {accounts.length === 1 && <p className="text-mute">계좌가 하나 있습니다.</p>}
              <ul>
                {accounts
                  .filter((a) => a.accountNo !== account.accountNo)
                  .map((a) => (
                    <li key={a.accountNo}>
                      <button
                        type="button"
                        onClick={() => select(a.accountNo)}
                        className="flex min-h-12 w-full items-center justify-between gap-3 border-b border-line text-left hover:bg-mist"
                      >
                        <span className="text-mute">{accountNo(a.accountNo)}</span>
                        <span className="font-semibold tabular-nums">{won(a.balance)}</span>
                      </button>
                    </li>
                  ))}
              </ul>
              {openError && <Alert>{openError}</Alert>}
              {accounts.length < MAX_ACCOUNTS && (
                <button type="button" onClick={open} disabled={trial || busy} className={secondary}>
                  {busy ? '만드는 중' : '계좌 만들기'}
                </button>
              )}
              <p className="text-sm text-mute">계좌는 {MAX_ACCOUNTS}개까지 만들 수 있습니다.</p>
            </section>
          </div>
        </div>
      </Page>
    </>
  )
}

function LimitForm({ account, onDone, onCancel }: { account: AccountDetail; onDone: (m: string) => void; onCancel: () => void }) {
  const [limit, setLimit] = useState(account.dailyLimit)
  const [password, setPassword] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const invalid = limit < 1 || limit > MAX_DAILY_LIMIT
  const raising = !invalid && limit > account.dailyLimit
  const used = account.dailyLimit - account.remainingLimit
  const change = (next: number) => {
    setLimit(next)
    setError('')
  }

  async function submit(event: FormEvent) {
    event.preventDefault()
    setBusy(true)
    setError('')
    try {
      await api(`/api/v1/accounts/${account.accountNo}/daily-limit`, {
        method: 'PATCH',
        body: { dailyLimit: limit, ...(raising ? { password } : {}) },
      })
      onDone('한도를 바꿨습니다')
    } catch (e) {
      setError((e as Error).message)
      setBusy(false)
    }
  }

  return (
    <form onSubmit={submit} className="flex flex-col gap-4">
      <AmountInput
        id="limit"
        label="새 1일 송금 한도"
        amount={limit}
        onChange={change}
        error={invalid}
        hint={
          invalid
            ? `1원부터 ${won(MAX_DAILY_LIMIT)}까지 입력할 수 있습니다.`
            : limit <= used
              ? `오늘 이미 ${won(used)}을 보내서, 저장하면 오늘은 더 보낼 수 없습니다.`
              : '저장하면 바로 적용됩니다. 한 번에 보낼 수 있는 금액은 최대 2,000,000원입니다.'
        }
        picks={[1_000_000, 3_000_000, 5_000_000, MAX_DAILY_LIMIT].map((n) => [shortWon(n), () => change(n)])}
      />
      {raising && (
        <Field
          id="limit-password"
          label="비밀번호 확인"
          type="password"
          autoComplete="new-password" // 본인 확인용이라 저장된 비밀번호가 채워지지 않게 한다. 크롬은 off를 무시할 수 있다.
          required
          hint="한도를 올릴 때만 확인합니다."
          value={password}
          onChange={(e) => setPassword(e.target.value)}
        />
      )}
      {error && <Alert>{error}</Alert>}
      <FormButtons submit={busy ? '저장하는 중' : '저장'} disabled={busy || invalid || limit === account.dailyLimit} onCancel={onCancel} />
    </form>
  )
}
