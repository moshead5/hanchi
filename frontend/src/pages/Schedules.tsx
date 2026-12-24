import { useState } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../api/client'
import type { Schedule, ScheduleList, ScheduleRun } from '../api/types'
import { useOnArrival } from '../components/Layout'
import Modal from '../components/Modal'
import { Alert, Loading, primary, Rows, secondary } from '../components/ui'
import { accountNo, day, hourName, seoulHour, time, weekday, won } from '../format'
import { useTrial } from '../session'
import { useLoad } from '../useLoad'

const dayAndHour = (iso: string) => `${weekday(iso)} ${hourName(seoulHour(iso))}`
const kind = (repeat: Schedule['repeat']) => (repeat === 'MONTHLY' ? '자동이체' : '예약 송금')

export default function Schedules() {
  const { data, error, reload } = useLoad(() => api<ScheduleList>('/api/v1/scheduled-transfers'), [])
  useOnArrival(reload)
  const trial = !!useTrial()
  const [canceling, setCanceling] = useState<Schedule>()
  // 알림은 목록에서 사라진 것과 함께 보이도록, 다시 불러온 뒤에 띄운다.
  const [notice, setNotice] = useState<{ message: string; before: ScheduleList }>()

  return (
    <main className="mx-auto flex w-full max-w-290 flex-col gap-8 px-6 pt-8 pb-12">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <h1 className="text-[34px] leading-tight font-bold">예약 송금과 자동이체</h1>
        {trial ? (
          <p className="text-mute">체험에서는 예약할 수 없습니다. 회원가입하면 해 볼 수 있습니다.</p>
        ) : (
          <Link to="/transfer" state={{ repeat: 'ONCE' }} className={primary}>
            새로 예약하기
          </Link>
        )}
      </div>
      {error && <Alert onRetry={reload}>{error}</Alert>}
      {!data && !error && <Loading />}
      {data && (
        <div className="flex flex-wrap items-start gap-x-7 gap-y-11">
          <section className="min-w-0 flex-[1.4_1_460px] border-t-2 border-ink pt-4.5">
            <div className="mb-2.5 flex flex-wrap items-center justify-between gap-x-4">
              <h2 className="text-xl font-semibold">보낼 예정</h2>
              <p role="status" className="font-medium text-sea">
                {notice && notice.before !== data && notice.message}
              </p>
            </div>
            {data.schedules.length === 0 && (
              <p className="border-t border-line py-6 text-mute">
                보낼 예정이 없습니다.{!trial && ' 송금 화면의 “언제 보낼까요?”에서 예약할 수 있습니다.'}
              </p>
            )}
            <ul>
              {data.schedules.map((schedule) => (
                <Item key={schedule.scheduleId} schedule={schedule} onCancel={trial ? undefined : () => setCanceling(schedule)} />
              ))}
            </ul>
          </section>
          <section className="min-w-0 flex-[1_1_320px] border-t-2 border-ink pt-4.5">
            <h2 className="mb-2.5 text-xl font-semibold">최근 결과</h2>
            {data.runs.length === 0 && <p className="border-t border-line py-6 text-mute">아직 보낸 예약이 없습니다.</p>}
            <ul>
              {data.runs.map((run) => (
                <Result key={run.runId} run={run} />
              ))}
            </ul>
          </section>
        </div>
      )}
      {canceling && data && (
        <Modal title={`${kind(canceling.repeat)} 취소`} onClose={() => setCanceling(undefined)}>
          <CancelForm
            schedule={canceling}
            onClose={() => setCanceling(undefined)}
            onDone={() => {
              setCanceling(undefined)
              setNotice({ message: '취소했습니다', before: data })
              reload()
            }}
          />
        </Modal>
      )}
    </main>
  )
}

function Item({ schedule, onCancel }: { schedule: Schedule; onCancel?: () => void }) {
  const { repeat, receiverName, amount, memo, firstRunAt, nextRunAt, retryAt, retryReason } = schedule
  const dayOfMonth = Number(new Date(Date.parse(firstRunAt) + 9 * 3_600_000).toISOString().slice(8, 10))
  return (
    <li className="flex flex-col gap-2 border-t border-line py-4">
      <div className="flex flex-wrap items-start justify-between gap-x-4 gap-y-2">
        <div className="min-w-0">
          <p className="text-[17px] wrap-anywhere">
            <strong className="font-semibold">{receiverName}</strong> <span className="text-mute">{memo}</span>
          </p>
          <p className="text-xl font-bold tabular-nums">{won(amount)}</p>
        </div>
        <button type="button" aria-haspopup="dialog" disabled={!onCancel} onClick={onCancel} className={`${secondary} !min-h-11 !px-4`}>
          예약 취소
        </button>
      </div>
      <p className="text-[15px]">
        <span className="font-semibold text-sea">{dayAndHour(nextRunAt)}</span>
        <span className="text-mute">
          {repeat === 'MONTHLY' ? `, 매달 ${dayOfMonth}일 자동이체` : ', 한 번'}
        </span>
      </p>
      <p className="text-sm text-mute">내 계좌 {accountNo(schedule.fromAccountNo)}에서 보냅니다.</p>
      {retryAt && (
        <p className="rounded-sm bg-[#fdece4] px-3.5 py-3 text-[15px] text-[#8a3408]">
          {retryReason} {hourName(seoulHour(retryAt))}에 다시 시도합니다.
        </p>
      )}
    </li>
  )
}

function Result({ run }: { run: ScheduleRun }) {
  return (
    <li className="grid grid-cols-[minmax(0,1fr)_auto] gap-x-3.5 border-t border-line py-3">
      <span className="wrap-anywhere">
        <strong className="font-semibold">{run.receiverName}</strong> <span className="text-mute">{run.memo}</span>
      </span>
      <span className={`text-right font-semibold tabular-nums ${run.failureReason ? 'text-mute line-through' : ''}`}>
        {won(run.amount)}
      </span>
      <span className="text-sm text-mute">
        {day(run.finishedAt)} {time(run.finishedAt)}, {kind(run.repeat)}
      </span>
      <span className={`text-right text-sm font-semibold ${run.failureReason ? 'text-danger' : 'text-sea'}`}>
        {run.failureReason ? '못 보냄' : '보냄'}
      </span>
      {run.failureReason && <span className="col-span-2 mt-1 text-[15px] text-danger">{run.failureReason}</span>}
    </li>
  )
}

function CancelForm({ schedule, onClose, onDone }: { schedule: Schedule; onClose: () => void; onDone: () => void }) {
  const [state, setState] = useState({ busy: false, error: '' })
  async function cancel() {
    setState({ busy: true, error: '' })
    try {
      await api(`/api/v1/scheduled-transfers/${schedule.scheduleId}`, { method: 'DELETE' })
      onDone()
    } catch (e) {
      setState({ busy: false, error: (e as Error).message })
    }
  }
  return (
    <>
      <Rows
        items={[
          ['받는 분', schedule.receiverName],
          ['금액', won(schedule.amount)],
          ['다음에 보낼 때', dayAndHour(schedule.nextRunAt)],
        ]}
      />
      {schedule.repeat === 'MONTHLY' && <p className="text-mute">취소하면 이번 달뿐 아니라 앞으로도 보내지 않습니다.</p>}
      {state.error && <Alert>{state.error}</Alert>}
      <div className="flex flex-wrap gap-2.5">
        <button type="button" onClick={cancel} disabled={state.busy} className={primary}>
          {state.busy ? '취소하는 중' : '예약 취소'}
        </button>
        <button type="button" onClick={onClose} className={secondary}>
          닫기
        </button>
      </div>
    </>
  )
}
