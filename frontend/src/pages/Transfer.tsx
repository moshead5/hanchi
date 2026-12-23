import { type FormEvent, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { api, ApiError, authorized } from '../api/client'
import type { AccountDetail, TransferRequest, TransferResult } from '../api/types'
import AccountSelect from '../components/AccountSelect'
import Ruler from '../components/Ruler'
import { Alert, chip, Field, Loading, primary, Rows, secondary } from '../components/ui'
import { accountNo, digits, won } from '../format'
import { useAccounts } from '../useAccounts'
import { useLoad } from '../useLoad'

const FEE = 500
const MAX_TRANSFER = 2_000_000
const STEPS = ['입력', '확인', '완료']

/** 확인 화면에 들어갈 때 정해지는 요청. 다시 보낼 때도 키와 내용을 바꾸지 않는다. */
interface Prepared {
  key: string
  holder: string
  body: TransferRequest
}

export default function Transfer() {
  const accounts = useAccounts()
  const { selected } = accounts
  const detail = useLoad(
    async () => (selected ? await api<AccountDetail>(`/api/v1/accounts/${selected.accountNo}`) : undefined),
    [selected?.accountNo],
  )
  const [form, setForm] = useState({ to: '', amount: 0, memo: '' })
  const [prepared, setPrepared] = useState<Prepared>()
  const [result, setResult] = useState<TransferResult>()
  const holder = useHolder(form.to, selected?.accountNo)

  const step = result ? 2 : prepared ? 1 : 0
  const account = detail.data?.accountNo === selected?.accountNo ? detail.data : undefined
  const error = accounts.error ?? detail.error

  let content
  if (error) {
    content = (
      <Alert
        onRetry={() => {
          accounts.reload()
          detail.reload()
        }}
      >
        {error}
      </Alert>
    )
  } else if (accounts.accounts?.length === 0) {
    content = (
      <p className="text-mute">
        아직 계좌가 없습니다. <Link to="/" className="font-semibold text-sea">홈에서 계좌 만들기</Link>
      </p>
    )
  } else if (!account || !accounts.accounts) {
    content = <Loading />
  } else {
    content = (
      <div className="flex flex-wrap items-start gap-7">
        <section className="min-w-0 flex-[1.4_1_460px] border-t-2 border-ink pt-4.5">
          {result && prepared ? (
            <Done
              prepared={prepared}
              result={result}
              onReset={() => {
                setForm({ to: '', amount: 0, memo: '' })
                setPrepared(undefined)
                setResult(undefined)
                accounts.reload()
                detail.reload()
              }}
            />
          ) : prepared ? (
            <Confirm
              prepared={prepared}
              balance={account.balance}
              onBack={() => {
                setPrepared(undefined)
                detail.reload()
              }}
              onDone={setResult}
            />
          ) : (
            <TransferForm
              accountSelect={
                <AccountSelect
                  id="from"
                  label="보내는 계좌"
                  accounts={accounts.accounts}
                  value={account.accountNo}
                  onChange={accounts.select}
                />
              }
              account={account}
              form={form}
              setForm={setForm}
              holder={holder}
              onNext={(name) =>
                setPrepared({
                  key: crypto.randomUUID(),
                  holder: name,
                  body: {
                    fromAccountNo: account.accountNo,
                    toAccountNo: form.to,
                    amount: form.amount,
                    ...(form.memo.trim() ? { memo: form.memo.trim() } : {}),
                  },
                })
              }
            />
          )}
        </section>
        <LedgerPreview amount={form.amount} holder={holder.name ?? '받는 분'} recorded={!!result} />
      </div>
    )
  }

  return (
    <main className="mx-auto flex w-full max-w-290 flex-col gap-8 px-6 pt-8 pb-12">
      <div className="flex flex-wrap items-center justify-between gap-x-7 gap-y-3">
        <h1 className="text-[34px] leading-tight font-bold">{['송금', '송금 확인', '송금 완료'][step]}</h1>
        <ol aria-label="진행 단계" className="flex gap-4.5 text-[15px]">
          {STEPS.map((name, i) => (
            <li
              key={name}
              aria-current={i === step ? 'step' : undefined}
              className={`flex items-center gap-2 ${i === step ? 'font-semibold' : 'text-mute'}`}
            >
              <span className={`size-3 rounded-full transition-colors ${i <= step ? 'bg-sea' : 'bg-[#c9cdd6]'}`} />
              {name}
            </li>
          ))}
        </ol>
      </div>
      {content}
    </main>
  )
}

interface Holder {
  name?: string
  error?: string
}

/** 계좌번호 12자리를 다 넣으면 받는 사람을 찾는다. */
function useHolder(to: string, from?: string): Holder {
  const [found, setFound] = useState<Holder & { to?: string }>({})
  const searchable = to.length === 12 && to !== from
  useEffect(() => {
    if (!searchable) return
    let current = true
    api<{ holderName: string }>(`/api/v1/accounts/${to}/holder`).then(
      ({ holderName }) => current && setFound({ to, name: holderName }),
      (e: Error) => current && setFound({ to, error: e.message }),
    )
    return () => {
      current = false
    }
  }, [to, searchable])
  if (to.length === 12 && to === from) return { error: '보내는 계좌와 받는 계좌가 같습니다.' }
  return searchable && found.to === to ? found : {}
}

interface FormProps {
  accountSelect: React.ReactNode
  account: AccountDetail
  form: { to: string; amount: number; memo: string }
  setForm: (form: FormProps['form']) => void
  holder: Holder
  onNext: (holderName: string) => void
}

function TransferForm({ accountSelect, account, form, setForm, holder, onNext }: FormProps) {
  const { amount } = form
  const max = Math.max(0, Math.min(account.balance - FEE, account.remainingLimit, MAX_TRANSFER))
  const frozen = account.status === 'FROZEN'
  let problem = ''
  if (frozen) problem = '동결된 계좌라 송금할 수 없습니다.'
  else if (amount > MAX_TRANSFER) problem = `한 번에 ${won(MAX_TRANSFER)}까지 보낼 수 있습니다.`
  else if (amount > account.remainingLimit) problem = `오늘 남은 한도 ${won(account.remainingLimit)}을 넘었습니다.`
  else if (amount > max) problem = `잔액이 부족합니다. 최대 ${won(max)}까지 보낼 수 있습니다.`

  const setAmount = (next: number) => setForm({ ...form, amount: next })
  const picks: [string, number][] = [
    ['+1만원', amount + 10_000],
    ['+5만원', amount + 50_000],
    ['최대 금액', max],
    ['지우기', 0],
  ]

  function submit(event: FormEvent) {
    event.preventDefault()
    if (holder.name) onNext(holder.name)
  }

  return (
    <form onSubmit={submit} className="flex flex-col gap-6">
      {accountSelect}
      <Field
        id="to"
        label="받는 계좌"
        inputMode="numeric"
        autoComplete="off"
        value={form.to}
        onChange={(e) => setForm({ ...form, to: digits(e.target.value, 12) })}
        error={!!holder.error}
        hint={
          holder.error ??
          (holder.name ? (
            <span className="font-medium text-sea">받는 분: {holder.name}</span>
          ) : form.to.length < 12 ? (
            '계좌번호 12자리를 입력하세요.'
          ) : (
            '받는 분을 찾고 있습니다.'
          ))
        }
      />
      <div className="flex flex-col gap-1.5">
        <label htmlFor="amount" className="text-[15px] font-medium">
          보낼 금액
        </label>
        <div className="flex items-baseline gap-2 border-b-2 border-sea">
          <input
            id="amount"
            inputMode="numeric"
            autoComplete="off"
            placeholder="0"
            value={amount ? amount.toLocaleString('ko-KR') : ''}
            onChange={(e) => setAmount(Number(digits(e.target.value, 9)))}
            aria-invalid={!!problem || undefined}
            aria-describedby="amount-hint"
            className="h-17 w-0 min-w-0 flex-1 text-[clamp(32px,9vw,46px)] font-bold tracking-tight"
          />
          <span className="text-[28px] font-semibold">원</span>
        </div>
        <p id="amount-hint" aria-live="polite" className={`text-[15px] ${problem ? 'text-danger' : 'text-mute'}`}>
          {problem || `수수료 ${won(FEE)} 별도, 최대 ${won(max)}까지 보낼 수 있습니다.`}
        </p>
        <div className="flex flex-wrap gap-2 pt-1.5">
          {picks.map(([name, next]) => (
            <button key={name} type="button" onClick={() => setAmount(next)} className={chip}>
              {name}
            </button>
          ))}
        </div>
      </div>
      <Field
        id="memo"
        label="받는 분에게 표시할 메모 (선택)"
        maxLength={50}
        value={form.memo}
        onChange={(e) => setForm({ ...form, memo: e.target.value })}
      />
      <button type="submit" disabled={!!problem || !amount || !holder.name} className={`${primary} min-h-13 text-[17px]`}>
        다음
      </button>
    </form>
  )
}

const post = ({ key, body }: Prepared) => ({ method: 'POST', body, headers: { 'Idempotency-Key': key } })

function Confirm({ prepared, balance, onBack, onDone }: { prepared: Prepared; balance: number; onBack: () => void; onDone: (r: TransferResult) => void }) {
  const [busy, setBusy] = useState(false)
  const [failure, setFailure] = useState<ApiError>()
  const { body, holder } = prepared
  const total = body.amount + FEE

  async function send() {
    setBusy(true)
    setFailure(undefined)
    try {
      onDone(await api<TransferResult>('/api/v1/transfers', post(prepared)))
    } catch (e) {
      setFailure(e as ApiError)
      setBusy(false)
    }
  }

  const uncertain = failure?.uncertain ?? false
  return (
    <div className="rise flex flex-col gap-6">
      <Route holder={holder} />
      <p className="text-[clamp(22px,6vw,28px)] leading-snug font-semibold">
        {holder}님에게
        <br />
        <strong className="text-[clamp(32px,9vw,46px)] font-bold tracking-tight">{won(body.amount)}</strong>을 보낼까요?
      </p>
      <Rows
        items={[
          ['받는 계좌', accountNo(body.toAccountNo)],
          ['수수료', won(FEE)],
          ['총 출금액', won(total)],
          ['송금 후 잔액', won(balance - total)],
          ['메모', body.memo ?? '없음'],
        ]}
      />
      {failure && (
        <Alert>
          {uncertain
            ? '송금 결과를 확인하지 못했습니다. 다시 확인을 눌러도 돈은 한 번만 나갑니다.'
            : failure.message}
        </Alert>
      )}
      <div className="flex flex-wrap gap-3">
        {/* 결과를 모르는 채로 내용을 고치면 새 송금이 되어 두 번 나갈 수 있다. */}
        {!uncertain && (
          <button type="button" onClick={onBack} disabled={busy} className={`${secondary} min-h-13 flex-[1_1_120px] text-[17px]`}>
            수정
          </button>
        )}
        {(!failure || uncertain) && (
          <button type="button" onClick={send} disabled={busy} className={`${primary} min-h-13 flex-[2_1_200px] text-[17px]`}>
            {busy ? '보내는 중' : uncertain ? '다시 확인' : '보내기'}
          </button>
        )}
      </div>
    </div>
  )
}

function Done({ prepared, result, onReset }: { prepared: Prepared; result: TransferResult; onReset: () => void }) {
  const [tries, setTries] = useState(1)
  const [replay, setReplay] = useState<{ busy?: boolean; error?: string; text?: string }>({})
  const { body, holder } = prepared

  async function sendAgain() {
    setReplay({ busy: true })
    try {
      const response = await authorized('/api/v1/transfers', post(prepared))
      const again = await response.json().catch(() => undefined)
      if (!response.ok) throw new Error(again?.message ?? '다시 요청하지 못했습니다. 잠시 후 눌러 주세요.')
      const { balance } = await api<AccountDetail>(`/api/v1/accounts/${body.fromAccountNo}`)
      if (response.headers.get('Idempotency-Replayed') !== 'true' || again?.txNo !== result.txNo) {
        throw new Error('처음과 다른 응답을 받았습니다. 거래 내역을 확인해 주세요.')
      }
      setTries(tries + 1)
      setReplay({
        text: `요청 ${tries + 1}번, 실제 송금 1건. 처음 결과를 그대로 돌려받았고 지금 잔액은 ${won(balance)}입니다.`,
      })
    } catch (e) {
      setReplay({ error: (e as Error).message })
    }
  }

  return (
    <div className="flex flex-col gap-6">
      <Route holder={holder} sent tries={tries} />
      <p role="status" className="rise text-[clamp(22px,6vw,28px)] leading-snug font-semibold [animation-delay:.4s]">
        {holder}님에게
        <br />
        <strong className="text-[clamp(32px,9vw,46px)] font-bold tracking-tight">{won(result.amount)}</strong>을 보냈습니다
      </p>
      <Rows
        items={[
          ['수수료', won(result.fee)],
          ['송금 후 잔액', won(result.balanceAfter)],
          ['거래번호', <span className="text-[13px]">{result.txNo}</span>],
        ]}
      />
      <div className="flex flex-col items-start gap-3 border-y border-line py-4">
        <p aria-live="polite" className={`text-[15px] ${replay.error ? 'text-danger' : ''}`}>
          {replay.error ??
            replay.text ??
            '응답을 못 받아 다시 요청해도 돈은 한 번만 나갑니다. 직접 눌러 확인해 보세요.'}
        </p>
        <button type="button" onClick={sendAgain} disabled={replay.busy} className={`${secondary} min-h-11`}>
          같은 요청 다시 보내기
        </button>
      </div>
      <div className="flex flex-wrap gap-3">
        <button type="button" onClick={onReset} className={`${secondary} min-h-13 flex-[1_1_160px] text-[17px]`}>
          새로 송금
        </button>
        <Link to={`/history?account=${body.fromAccountNo}`} className={`${primary} min-h-13 flex-[1_1_160px] text-[17px]`}>
          거래 내역 보기
        </Link>
      </div>
    </div>
  )
}

/** 동전이 나에게서 받는 분에게 날아간다. 같은 요청을 다시 보내면 중간에 막혀 돌아온다. */
function Route({ holder, sent = false, tries = 1 }: { holder: string; sent?: boolean; tries?: number }) {
  const coin = 'absolute top-3 flex size-8 items-center justify-center rounded-full border-3 border-white text-sm font-bold text-white shadow-md'
  const person = 'flex size-14 shrink-0 items-center justify-center rounded-full text-xl font-semibold'
  return (
    <div aria-hidden="true" className="flex items-center gap-3">
      <span className={`${person} bg-[#ffe3d3] text-[#8a3408]`}>나</span>
      <div className="relative h-14 grow">
        <div className="absolute inset-x-0 top-6.75 border-t-2 border-dashed border-[#8cc3e0]" />
        <span className={`${coin} bg-sea ${sent ? 'fly left-[calc(100%-32px)]' : 'left-0'}`}>원</span>
        {tries > 1 && (
          <>
            <span key={tries} className={`${coin} bounce-back left-0 bg-coral opacity-0`}>원</span>
            <span className="pop absolute -top-0.5 left-1/2 h-15 w-1 rounded-sm bg-coral" />
          </>
        )}
      </div>
      <span className={`${person} bg-[#d3ecf5] text-sea`}>{holder[0]}</span>
    </div>
  )
}

function LedgerPreview({ amount, holder, recorded }: { amount: number; holder: string; recorded: boolean }) {
  const fee = amount ? FEE : 0
  const total = amount + fee
  const share = (n: number) => (total ? `${(n / total) * 100}%` : '0%')
  return (
    <aside className="flex min-w-0 flex-[1_1_340px] flex-col gap-5 bg-mist p-[clamp(20px,3vw,28px)]">
      <div>
        <h2 className="text-xl font-semibold">{recorded ? '원장에 기록됐습니다' : '원장에 이렇게 기록됩니다'}</h2>
        <p className="mt-1 text-[15px] text-mute">보낸 쪽과 받은 쪽의 합은 항상 같습니다.</p>
      </div>
      <LedgerBar name="나" side="차변" amount={total} width={share(total)} className="rounded-r bg-coral" />
      <LedgerBar name={holder} side="대변" amount={amount} width={share(amount)} className="rounded-r bg-sea" />
      <LedgerBar name="수수료 수익" side="대변" amount={fee} width={share(fee)} className="ml-auto min-w-1 bg-sea" />
      <Ruler height={16} className="text-edge" />
      <div className="flex items-baseline justify-between gap-3">
        <span className="font-medium">차변 합계 − 대변 합계</span>
        <span className="text-[32px] font-bold whitespace-nowrap">{won(total - amount - fee)}</span>
      </div>
    </aside>
  )
}

function LedgerBar({ name, side, amount, width, className }: { name: string; side: string; amount: number; width: string; className: string }) {
  return (
    <div className="flex flex-col gap-1.5">
      <div className="flex items-baseline justify-between gap-3">
        <span>
          <strong className="font-semibold">{name}</strong> <span className="text-sm text-mute">{side}</span>
        </span>
        <span className="font-semibold whitespace-nowrap tabular-nums">{won(amount)}</span>
      </div>
      <div className={`h-5 transition-[width] duration-400 ${className}`} style={{ width }} />
    </div>
  )
}
