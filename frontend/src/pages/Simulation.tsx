import { type ReactNode, useEffect, useState } from 'react'
import { api } from '../api/client'
import type { Simulation as Status } from '../api/types'
import AdminTitle from '../components/AdminTitle'
import TransferCircle, { sum } from '../components/TransferCircle'
import { Alert, Loading, secondary } from '../components/ui'
import { day, time, won } from '../format'
import { useTrial } from '../session'
import { useLoad } from '../useLoad'

const PATH = '/api/v1/admin/transfer-simulation'
const POLL_MS = 300

/** 움직임을 줄이도록 설정한 사람에게는 숫자만 바뀌는 멈춘 그림을 보여준다. */
const still = () => window.matchMedia('(prefers-reduced-motion: reduce)').matches

const count = (n: number) => `${n.toLocaleString('ko-KR')}건`

export default function Simulation() {
  const { data, error, reload } = useLoad(() => api<Status>(PATH), [])
  const [starting, setStarting] = useState({ busy: false, error: '' })
  const [play, setPlay] = useState<'live' | 'replay'>()
  /** 그림에 보여준 송금 수 */
  const [drawn, setDrawn] = useState(0)
  const trial = !!useTrial()
  const running = data?.status === 'RUNNING'

  useEffect(() => {
    if (!running) return
    if (!still()) setPlay('live')
    const timer = setTimeout(reload, POLL_MS)
    return () => clearTimeout(timer)
    // 새 응답이 올 때마다 한 번만 다음 확인을 예약한다.
  }, [data])

  async function start() {
    setStarting({ busy: true, error: '' })
    setDrawn(0)
    try {
      await api(PATH, { method: 'POST' })
      setStarting({ busy: false, error: '' })
    } catch (e) {
      setStarting({ busy: false, error: (e as Error).message })
    }
    reload()
  }

  if (trial && data?.status === 'READY') return <Example />

  if (!data) {
    return (
      <>
        <Title />
        <main className="mx-auto w-full max-w-290 px-6 pt-8 pb-14">
          {error ? <Alert onRetry={reload}>{error}</Alert> : <Loading />}
        </main>
      </>
    )
  }

  const { accounts, result } = data
  const busy = running || !!play
  const startTotal = accounts.reduce((total, a) => total + a.startBalance, 0)
  const sent = play ? drawn : data.succeeded

  return (
    <>
      <Title />
      <main className="mx-auto flex w-full max-w-290 flex-col gap-9 px-6 pt-8 pb-14">
        {error && <Alert onRetry={reload}>{error}</Alert>}
        <section className="flex flex-wrap overflow-hidden rounded-sm bg-linear-to-b from-[#0a4a80] to-[#03213f] text-white">
          <div className="min-w-0 flex-[1.5_1_440px] p-3">
            <TransferCircle data={data} play={play} onCount={setDrawn} onEnd={() => setPlay(undefined)} />
          </div>
          <div className="flex min-w-0 flex-[1_1_320px] flex-col justify-center gap-5 p-[clamp(20px,3vw,32px)]">
            <div>
              <h2 className="text-[26px] leading-snug font-semibold">
                {count(data.total)}을 한꺼번에 보내도
                <br />
                합계는 그대로입니다
              </h2>
              <p role="status" className="mt-2 text-[15px] text-foam">
                {play === 'replay'
                  ? '서버가 보냈던 송금을 끝난 순서대로 다시 보여줍니다.'
                  : busy
                    ? `서버가 지금 ${data.concurrency}건씩 동시에 보내고 있습니다.`
                    : trial
                      ? `서버가 시연용 계좌 20개로 실제 송금을 ${data.concurrency}건씩 동시에 보낸 결과입니다.`
                      : `누르면 서버가 시연용 계좌 20개로 실제 송금을 ${data.concurrency}건씩 동시에 보냅니다.`}
              </p>
            </div>
            <div>
              <div className="flex items-baseline justify-between">
                <span>보낸 송금</span>
                <strong className="text-[22px] font-semibold tabular-nums">{count(sent)}</strong>
              </div>
              <div aria-hidden="true" className="mt-2 h-2 bg-white/15">
                <div className="h-full bg-peach" style={{ width: `${(sent / data.total) * 100}%` }} />
              </div>
            </div>
            <dl className="tabular-nums">
              <Line name="처음 합계">{accounts.length ? won(startTotal) : '-'}</Line>
              <Line name="지금 합계">{accounts.length ? won(sum(data)) : '-'}</Line>
              <div className="flex items-baseline justify-between border-t border-white/20 pt-2.5">
                <dt>차이</dt>
                <dd className="text-[34px] leading-tight font-bold">
                  {accounts.length ? won(sum(data) - startTotal) : '-'}
                </dd>
              </div>
            </dl>
            {starting.error && <Alert>{starting.error}</Alert>}
            {data.status === 'FAILED' && !starting.error && (
              <Alert>도중에 멈췄습니다. 시연용 계좌가 잠기거나 정지되지 않았는지 확인하고 다시 눌러 주세요.</Alert>
            )}
            <div className="flex flex-wrap gap-2.5">
              {!trial && (
                <button type="button" onClick={start} disabled={starting.busy || busy} className={`${secondary} grow`}>
                  {busy && play !== 'replay' ? '보내는 중' : `${count(data.total)} ${result ? '새로 ' : ''}보내기`}
                </button>
              )}
              {result && !busy && !still() && (
                <button
                  type="button"
                  onClick={() => {
                    setDrawn(0)
                    setPlay('replay')
                  }}
                  className="min-h-12 px-3 font-semibold text-white underline underline-offset-4"
                >
                  다시 보기
                </button>
              )}
            </div>
          </div>
        </section>
        {result && !busy && <Checked data={data} result={result} />}
      </main>
    </>
  )
}

/** 체험에서는 새로 보낼 수 없으므로, 서버를 켠 뒤 관리자가 보낸 적이 없으면 예전 결과를 그림으로 보여준다. */
const Example = () => (
  <>
    <Title />
    <main className="mx-auto w-full max-w-290 px-6 pt-8 pb-14">
      <p className="mb-5">
        누르면 실제 거래 1,000건이 장부에 남아 지울 수 없으므로, 보내기는 관리자만 할 수 있습니다. 아래는 예전에 관리자가 실행한 화면입니다.
      </p>
      <img
        src="/transfer-simulation.png"
        alt="송금 1,000건을 동시에 보내는 동안 합계의 차이가 0원인 화면"
        className="w-full border border-line"
      />
    </main>
  </>
)

const Title = () => (
  <AdminTitle title="동시 송금" about="송금이 한꺼번에 몰려도 돈이 1원도 틀리지 않는지 직접 눌러서 확인합니다." />
)

const Line = ({ name, children }: { name: string; children: ReactNode }) => (
  <div className="flex justify-between border-t border-white/20 py-2">
    <dt className="text-foam">{name}</dt>
    <dd className="font-semibold">{children}</dd>
  </div>
)

function Checked({ data, result }: { data: Status; result: NonNullable<Status['result']> }) {
  const seconds = result.elapsedMs / 1000
  const lost = data.succeeded !== result.recorded
  return (
    <section className="rise">
      <h2 className="border-t-2 border-ink pt-4 text-xl font-semibold">서버가 확인한 결과</h2>
      <dl className="mt-4 grid gap-x-10 gap-y-6 sm:grid-cols-2 lg:grid-cols-4">
        <Item name="성공" value={count(data.succeeded)} bad={data.rejected > 0}>
          {data.rejected ? `${count(data.rejected)}은 거절됐습니다. 계좌가 정지됐거나 1일 한도를 넘었습니다` : '거절된 송금이 없습니다'}
        </Item>
        <Item name="DB에 적힌 송금" value={count(result.recorded)} bad={lost}>
          {lost ? '성공한 수와 다릅니다' : '빠지거나 두 번 적힌 송금이 없습니다'}
        </Item>
        <Item name="잔액이 틀린 계좌" value={`${result.wrongAccounts}개`} bad={result.wrongAccounts > 0}>
          송금을 하나씩 더하고 뺀 값과 DB의 잔액을 계좌마다 비교했습니다
        </Item>
        <Item name="걸린 시간" value={`${seconds.toFixed(1)}초`}>
          1초에 {count(Math.round(data.succeeded / Math.max(seconds, 0.001)))}꼴로 처리했습니다
        </Item>
      </dl>
      <p className="mt-6 text-sm text-mute">
        {data.startedAt && `${day(data.startedAt)} ${time(data.startedAt)}에 실행했습니다. `}
        실제 거래로 남아 그날 정산에도 들어갑니다. 다른 회원의 계좌는 쓰지 않습니다.
      </p>
    </section>
  )
}

const Item = ({ name, value, bad, children }: { name: string; value: string; bad?: boolean; children: ReactNode }) => (
  <div className="border-t border-line pt-3">
    <dt className="font-medium text-mute">{name}</dt>
    <dd className={`text-[30px] leading-tight font-bold tabular-nums ${bad ? 'text-coral' : 'text-sea'}`}>{value}</dd>
    <dd className="mt-1.5 text-[15px] text-mute">{children}</dd>
  </div>
)
