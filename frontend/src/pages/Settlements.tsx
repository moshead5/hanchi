import { type FormEvent, useEffect, useRef, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { api } from '../api/client'
import type { Diff, Settlement, SettlementDetail, SettlementStatus } from '../api/types'
import AdminTitle from '../components/AdminTitle'
import Modal from '../components/Modal'
import Split, { reveal, splitItem } from '../components/Split'
import { Alert, chip, Field, Loading, primary, Rows, secondary } from '../components/ui'
import { accountNo, fullDay, isoDay, time, weekday, won } from '../format'
import { useTrial } from '../session'
import { useLoad } from '../useLoad'

const PATH = '/api/v1/admin/settlements'
const PERIODS = [7, 30, 90]
const STATUS: Record<SettlementStatus, string> = {
  RUNNING: '정산 중',
  COMPLETED: '완료',
  MISMATCH: '안 맞음',
  FAILED: '실패',
}
const CHECKS: [Diff['checkType'], string, string][] = [
  ['V1', '거래 하나하나', '거래마다 보낸 쪽과 받은 쪽 금액이 같은지 봅니다.'],
  ['V2', '하루 끝 잔액', '전날 잔액에 그날 거래를 더하고 뺀 값이 마지막 거래 때 적힌 잔액과 같은지 봅니다.'],
  ['V3', '지금 잔액', '지금 계좌 잔액이 마지막 거래 때 적힌 잔액과 같은지 봅니다.'],
  ['V4', '전체 돈', '충전으로 들어온 돈이 회원 잔액과 수수료의 합과 같은지 봅니다.'],
]
const bad = (status: SettlementStatus) => status === 'MISMATCH' || status === 'FAILED'
const heading = 'mb-1.5 text-[17px] font-semibold'

const run = (date: string) => api(`${PATH}/${date}/run`, { method: 'POST' })

export default function Settlements() {
  const [params, setParams] = useSearchParams()
  const trial = !!useTrial()
  const [days, setDays] = useState(30)
  const [asking, setAsking] = useState(false)
  const [version, setVersion] = useState(0)
  // 상세에서 받은 최신 상태. 목록을 다시 불러오지 않고 덮어쓴다.
  const [fresh, setFresh] = useState<Record<string, Settlement>>({})
  const detail = useRef<HTMLElement>(null)

  const from = isoDay(days)
  const { data, error, reload } = useLoad(
    () => api<{ settlements: Settlement[] }>(`${PATH}?from=${from}&to=${isoDay(0)}`),
    [from],
  )
  const byDate = Object.fromEntries((data?.settlements ?? []).map((s) => [s.businessDate, s]))
  const settlements = Object.values({ ...byDate, ...fresh })
    .filter((s) => s.businessDate >= from)
    .sort((a, b) => b.businessDate.localeCompare(a.businessDate))
  const selected = params.get('date') ?? settlements[0]?.businessDate

  function pick(date: string) {
    setParams({ date }, { replace: true })
    reveal(detail.current)
  }

  return (
    <>
      <AdminTitle title="정산" about="하루 동안 오간 돈이 1원까지 맞는지 네 가지로 확인합니다.">
        <button type="button" aria-haspopup="dialog" disabled={trial} onClick={() => setAsking(true)} className={secondary}>
          날짜 골라 정산하기
        </button>
      </AdminTitle>
      <Split
        listLabel="정산 목록"
        detailLabel="정산 상세"
        detailRef={detail}
        top={
          <div role="group" aria-label="기간" className="mb-4 flex gap-2">
            {PERIODS.map((n) => (
              <button
                key={n}
                type="button"
                aria-pressed={days === n}
                onClick={() => setDays(n)}
                className={`${chip} aria-pressed:border-sea aria-pressed:bg-sea aria-pressed:text-white`}
              >
                {n}일
              </button>
            ))}
          </div>
        }
        list={
          <>
            {error && <Alert onRetry={reload}>{error}</Alert>}
            {!data && !error && <Loading />}
            {data && !settlements.length && (
              <p className="border-t-2 border-ink py-4 text-mute">이 기간에 정산한 날이 없습니다.{!trial && ' 위의 "날짜 골라 정산하기"로 시작하세요.'}</p>
            )}
            {settlements.length > 0 && (
              <ul className="border-t-2 border-ink">
                {settlements.map((s) => {
                  const on = s.businessDate === selected
                  const sub = on ? 'text-foam' : 'text-mute'
                  return (
                    <li key={s.businessDate} className="border-b border-reef">
                      <button
                        type="button"
                        aria-current={on}
                        onClick={() => pick(s.businessDate)}
                        className={`${splitItem} grid grid-cols-[minmax(0,1fr)_auto] content-center items-baseline gap-x-3`}
                      >
                        <span className="font-medium">{weekday(s.businessDate)}</span>
                        <span className={`text-[15px] font-semibold ${bad(s.status) ? (on ? 'text-peach' : 'text-[#b04409]') : on ? '' : 'text-sea'}`}>
                          {STATUS[s.status]}
                        </span>
                        <span className={`text-[13px] tabular-nums ${sub}`}>
                          송금 {s.transferCount.toLocaleString('ko-KR')}건, {won(s.transferAmount)}
                        </span>
                        {s.diffCount > 0 && <span className={`text-right text-[13px] ${sub}`}>처리 전 {s.diffCount}건</span>}
                      </button>
                    </li>
                  )
                })}
              </ul>
            )}
          </>
        }
      >
        {selected && (
          <Detail
            key={`${selected}-${version}`}
            date={selected}
            onLoaded={(s) => setFresh((old) => ({ ...old, [s.businessDate]: s }))}
          />
        )}
      </Split>
      {asking && (
        <Modal title="날짜 골라 정산하기" onClose={() => setAsking(false)}>
          <RunForm
            onCancel={() => setAsking(false)}
            onDone={(date) => {
              setAsking(false)
              setVersion((v) => v + 1)
              pick(date)
            }}
          />
        </Modal>
      )}
    </>
  )
}

function Detail({ date, onLoaded }: { date: string; onLoaded: (settlement: Settlement) => void }) {
  const { data, error, reload } = useLoad(() => api<SettlementDetail>(`${PATH}/${date}`), [date])
  const [starting, setStarting] = useState({ busy: false, error: '' })
  const trial = !!useTrial()
  const [fixing, setFixing] = useState<Diff>()
  // 정산 중에는 이전 실행의 값이 남아 있을 수 있어 결과를 보여주지 않는다.
  const running = data?.settlement.status === 'RUNNING'

  useEffect(() => {
    if (!data) return
    onLoaded(data.settlement)
    if (!running) return
    const timer = setTimeout(reload, 1500)
    return () => clearTimeout(timer)
    // 새 응답이 올 때마다 한 번만 다음 확인을 예약한다.
  }, [data])

  if (!data) return error ? <Alert onRetry={reload}>{error}</Alert> : <Loading />
  const { settlement: s, diffs } = data
  const checked = s.status === 'COMPLETED' || s.status === 'MISMATCH'
  const open = diffs.filter((d) => !d.resolvedAt)

  async function again() {
    setStarting({ busy: true, error: '' })
    try {
      await run(date)
      setStarting({ busy: false, error: '' })
      reload()
    } catch (e) {
      setStarting({ busy: false, error: (e as Error).message })
    }
  }

  return (
    <>
      <div className="border-t-2 border-ink pt-4.5">
        <div className="flex flex-wrap items-start justify-between gap-x-6 gap-y-3">
          <div>
            <h2 className="text-[28px] leading-snug font-bold">{fullDay(date)}</h2>
            <p role="status" className={`font-semibold ${bad(s.status) ? 'text-coral' : 'text-sea'}`}>
              {s.status === 'COMPLETED' && (diffs.length ? '안 맞는 것을 모두 처리하고 정산을 끝냈습니다' : '1원까지 맞습니다')}
              {s.status === 'RUNNING' && '정산하고 있습니다. 끝나면 결과가 나타납니다.'}
              {s.status === 'FAILED' && '정산이 중간에 멈췄습니다. 다시 정산하면 멈춘 곳부터 이어집니다.'}
              {s.status === 'MISMATCH' &&
                (open.length ? `맞지 않는 것이 ${open.length}건 있습니다` : '모두 처리했습니다. 다시 정산하면 끝납니다.')}
            </p>
          </div>
          {bad(s.status) && (
            <button type="button" onClick={again} disabled={trial || starting.busy} className={open.length ? secondary : primary}>
              다시 정산하기
            </button>
          )}
        </div>
        {starting.error && <div className="mt-3"><Alert>{starting.error}</Alert></div>}
        {error && <div className="mt-3"><Alert onRetry={reload}>{error}</Alert></div>}
      </div>

      {checked && <Balance debit={s.debitTotal} credit={s.creditTotal} />}

      {checked && (
        <section>
          <h3 className={heading}>확인 결과</h3>
          <ul>
            {CHECKS.map(([type, name, about]) => {
              const found = diffs.filter((d) => d.checkType === type)
              const left = found.filter((d) => !d.resolvedAt).length
              return (
                <li key={type} className="grid grid-cols-[minmax(0,1fr)_auto] gap-x-5 border-t border-line py-3">
                  <div>
                    <p className="font-semibold">{name}</p>
                    <p className="text-sm text-mute">{about}</p>
                    {type === 'V4' && (
                      <p className="mt-1 text-sm tabular-nums">
                        {won(data.cashBalance)} {data.cashBalance === data.memberBalance + data.feeBalance + data.salesBalance ? '=' : '≠'} 회원 {won(data.memberBalance)} + 수수료 {won(data.feeBalance)}
                        {data.salesBalance !== 0 && ` + 가맹점에 줄 돈 ${won(data.salesBalance)}`}
                      </p>
                    )}
                  </div>
                  <strong className={left ? 'text-coral' : 'text-sea'}>
                    {left ? `안 맞음 ${left}건` : found.length ? `처리함 ${found.length}건` : '맞음'}
                  </strong>
                </li>
              )
            })}
          </ul>
        </section>
      )}

      {!running && diffs.length > 0 && (
        <section>
          <h3 className={heading}>안 맞는 것</h3>
          <ul>
            {diffs.map((d) => (
              <li key={d.id} className="flex flex-wrap items-center justify-between gap-x-6 gap-y-2 border-t border-line py-3">
                <div className="min-w-0 flex-[1_1_300px]">
                  <p className="font-medium wrap-anywhere">
                    {CHECKS.find(([type]) => type === d.checkType)?.[1]}
                    {d.accountNo && `, 계좌 ${accountNo(d.accountNo)}`}
                    {d.txNo && `, 거래 ${d.txNo}`}
                  </p>
                  <p className="text-[15px] text-mute tabular-nums">
                    {won(d.expected)}이어야 하는데 {won(d.actual)}입니다. 차이 {won(Math.abs(d.actual - d.expected))}
                  </p>
                  {d.resolvedAt && (
                    <p className="mt-1 text-[15px] wrap-anywhere">
                      <strong className="text-sea">처리함</strong> {d.resolution}
                    </p>
                  )}
                </div>
                {!d.resolvedAt && (
                  <button type="button" aria-haspopup="dialog" disabled={trial} onClick={() => setFixing(d)} className={chip}>
                    처리 내용 적기
                  </button>
                )}
              </li>
            ))}
          </ul>
        </section>
      )}

      {!running && (
        <section>
          <h3 className={heading}>하루 합계</h3>
          <Rows
            items={[
              ['충전', won(s.chargeAmount)],
              ['송금', `${s.transferCount.toLocaleString('ko-KR')}건, ${won(s.transferAmount)}`],
              ['송금 취소', won(s.reversalAmount)],
              ...(s.paymentAmount ? [['카드 결제', won(s.paymentAmount)] as [string, string]] : []),
              ...(s.refundAmount ? [['결제 환불', won(s.refundAmount)] as [string, string]] : []),
              ...(s.payoutAmount ? [['가맹점에 지급', won(s.payoutAmount)] as [string, string]] : []),
              ...(s.feeAmount ? [['수수료', won(s.feeAmount)] as [string, string]] : []),
              ['확인한 계좌', `${data.accountCount.toLocaleString('ko-KR')}개`],
              ['정산한 시각', `${fullDay(s.startedAt)} ${time(s.startedAt)}`],
            ]}
          />
        </section>
      )}

      {fixing && (
        <Modal title="처리 내용 적기" onClose={() => setFixing(undefined)}>
          <FixForm
            diff={fixing}
            onCancel={() => setFixing(undefined)}
            onDone={() => {
              setFixing(undefined)
              reload()
            }}
          />
        </Modal>
      )}
    </>
  )
}

/** 보낸 쪽과 받은 쪽을 같은 눈금의 막대로 보여준다. 길이가 같으면 맞은 것이다. */
function Balance({ debit, credit }: { debit: number; credit: number }) {
  const max = Math.max(debit, credit, 1)
  const gap = Math.abs(debit - credit)
  return (
    <section>
      <h3 className="text-[17px] font-semibold">오간 돈 합계</h3>
      <p className="mt-0.5 mb-3 text-sm text-mute">모든 거래는 보낸 쪽과 받은 쪽에 한 번씩 적습니다. 충전은 시스템이 보낸 쪽입니다.</p>
      <dl className="flex flex-col gap-3">
        {([['보낸 쪽', debit, 'bg-sea'], ['받은 쪽', credit, 'bg-sea-light']] as const).map(([name, value, color]) => (
          <div key={name} className="grid grid-cols-[auto_1fr] items-center gap-x-4 gap-y-1.5">
            <dt className="text-mute">{name}</dt>
            <dd className="text-right text-lg font-semibold tabular-nums">{won(value)}</dd>
            <div aria-hidden="true" className="col-span-2 h-3.5 bg-mist">
              <div className={`grow-x h-full ${color}`} style={{ width: `${(value / max) * 100}%` }} />
            </div>
          </div>
        ))}
        <div className="flex items-baseline justify-between border-t border-line pt-3">
          <dt className="font-semibold">차이</dt>
          <dd className={`text-2xl font-bold tabular-nums ${gap ? 'text-coral' : 'text-sea'}`}>{won(gap)}</dd>
        </div>
      </dl>
    </section>
  )
}

function RunForm({ onDone, onCancel }: { onDone: (date: string) => void; onCancel: () => void }) {
  const [date, setDate] = useState(isoDay(1))
  const [state, setState] = useState({ busy: false, error: '' })

  async function submit(event: FormEvent) {
    event.preventDefault()
    setState({ busy: true, error: '' })
    try {
      await run(date)
      onDone(date)
    } catch (e) {
      setState({ busy: false, error: (e as Error).message })
    }
  }

  return (
    <form onSubmit={submit} className="flex flex-col gap-4">
      <Field id="date" label="정산할 날짜" type="date" required max={isoDay(1)} hint="어제까지 고를 수 있습니다. 전날 정산이 끝나 있어야 합니다." value={date} onChange={(e) => setDate(e.target.value)} />
      {state.error && <Alert>{state.error}</Alert>}
      <div className="flex flex-wrap gap-2.5">
        <button type="submit" disabled={state.busy || !date} className={primary}>
          {state.busy ? '시작하는 중' : '정산하기'}
        </button>
        <button type="button" onClick={onCancel} className={secondary}>
          취소
        </button>
      </div>
    </form>
  )
}

function FixForm({ diff, onDone, onCancel }: { diff: Diff; onDone: () => void; onCancel: () => void }) {
  const [resolution, setResolution] = useState('')
  const [state, setState] = useState({ busy: false, error: '' })

  async function submit(event: FormEvent) {
    event.preventDefault()
    setState({ busy: true, error: '' })
    try {
      await api(`/api/v1/admin/diffs/${diff.id}`, { method: 'PATCH', body: { resolution: resolution.trim() } })
      onDone()
    } catch (e) {
      setState({ busy: false, error: (e as Error).message })
    }
  }

  return (
    <form onSubmit={submit} className="flex flex-col gap-4">
      <p>금액을 고치는 기능이 아닙니다. 왜 안 맞았고 어떻게 처리했는지 적어 둡니다.</p>
      <Field id="resolution" label="원인과 처리 내용" maxLength={200} autoComplete="off" required hint="관리 기록에도 남습니다. 200자까지 쓸 수 있습니다." value={resolution} onChange={(e) => setResolution(e.target.value)} />
      {state.error && <Alert>{state.error}</Alert>}
      <div className="flex flex-wrap gap-2.5">
        <button type="submit" disabled={state.busy || !resolution.trim()} className={primary}>
          {state.busy ? '남기는 중' : '처리 내용 적기'}
        </button>
        <button type="button" onClick={onCancel} className={secondary}>
          취소
        </button>
      </div>
    </form>
  )
}
