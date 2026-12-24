import { type ReactNode, useEffect } from 'react'
import { api } from '../api/client'
import type { ServerStatus as Status } from '../api/types'
import AdminTitle from '../components/AdminTitle'
import { Alert, Loading } from '../components/ui'
import { fullDay, time } from '../format'
import { useLoad } from '../useLoad'

const REFRESH_SECONDS = 15
const SLOW_MS = 300
const DISK_FULL_PERCENT = 85

const count = (n: number) => n.toLocaleString('ko-KR')
const gigabytes = (bytes: number) => `${count(Math.round(bytes / 1e9))}GB`
/** 접속이 적을 때 0.4건이 0건으로 보이지 않게 한다. */
const perMinute = (n: number) => `${n > 0 && n < 10 ? n.toFixed(1) : count(Math.round(n))}건`
const seconds = (ms: number) => `${(ms / 1000).toFixed(ms < 100 ? 3 : 2)}초`

export default function ServerStatus() {
  const { data, error, reload } = useLoad(() => api<Status>('/api/v1/admin/server-status'), [])

  useEffect(() => {
    // 보고 있지 않은 탭에서는 요청을 보내지 않는다.
    const refresh = () => {
      if (!document.hidden) reload()
    }
    const timer = setInterval(refresh, REFRESH_SECONDS * 1000)
    document.addEventListener('visibilitychange', refresh)
    return () => {
      clearInterval(timer)
      document.removeEventListener('visibilitychange', refresh)
    }
  }, [])

  return (
    <>
      <AdminTitle title="서버 상태" about="서버가 잘 돌아가는지 한눈에 봅니다. 15초마다 새로 확인합니다." />
      <main className="mx-auto flex w-full max-w-290 flex-col gap-8 px-6 pt-8 pb-14">
        {error && (
          <Alert onRetry={reload}>
            {error}
            {data && ` 아래는 ${time(data.checkedAt)}에 확인한 상태입니다.`}
          </Alert>
        )}
        {data ? <Report status={data} stale={!!error} /> : !error && <Loading />}
      </main>
    </>
  )
}

function Report({ status: { checkedAt, startedAt, databaseUp, traffic, disk }, stale }: { status: Status; stale: boolean }) {
  const diskPercent = disk && Math.round((disk.usedBytes / disk.totalBytes) * 100)
  const slow = (traffic?.responseTimeMs ?? 0) > SLOW_MS
  const full = (diskPercent ?? 0) >= DISK_FULL_PERCENT
  const problems = [
    !databaseUp && 'DB에 연결되지 않습니다',
    !!traffic?.errors && `24시간 안에 오류가 ${count(traffic.errors)}건 났습니다`,
    slow && '응답이 느립니다',
    full && '디스크가 거의 찼습니다',
  ].filter(Boolean)
  const unknown = !traffic || !disk

  return (
    <>
      {!stale && (
        <div role="status" className="border-t-2 border-ink pt-4.5">
          <h2 className={`text-[28px] leading-snug font-bold ${problems.length ? 'text-coral' : 'text-sea'}`}>
            {problems.length ? '확인할 것이 있습니다' : unknown ? '앱과 DB는 정상입니다' : '모두 정상입니다'}
          </h2>
          {problems.length > 0 && <p className="mt-1 font-medium">{problems.join(', ')}.</p>}
          {unknown && (
            <p className="mt-1 text-mute">모니터링에서 값을 받지 못해 일부는 보여주지 못합니다.</p>
          )}
        </div>
      )}

      <dl className="grid gap-x-10 gap-y-7 sm:grid-cols-2 lg:grid-cols-3">
        <Item name="앱 서버" value={stale ? '모름' : '정상'} good={!stale}>
          {fullDay(startedAt)} {time(startedAt)}에 켜짐
        </Item>
        <Item name="DB" value={databaseUp ? '정상' : '연결 안 됨'} good={databaseUp && !stale} bad={!databaseUp}>
          {databaseUp ? '회원과 거래를 읽고 쓸 수 있습니다' : '로그인과 송금이 되지 않습니다'}
        </Item>
        <Item name="디스크" value={disk ? `${diskPercent}%` : null} bad={full}>
          {disk && (
            <>
              <span aria-hidden="true" className="mt-1 mb-2 block h-2.5 bg-mist">
                <span className={`block h-full ${full ? 'bg-coral' : 'bg-sea'}`} style={{ width: `${diskPercent}%` }} />
              </span>
              {gigabytes(disk.totalBytes)} 중 {gigabytes(disk.usedBytes)} 사용
            </>
          )}
        </Item>
        <Item name="1분당 요청" value={traffic && perMinute(traffic.requestsPerMinute)}>
          최근 5분 평균. 이 화면이 보내는 요청은 뺍니다
        </Item>
        <Item
          name="응답 시간"
          value={traffic && (traffic.responseTimeMs === null ? '접속 없음' : seconds(traffic.responseTimeMs))}
          bad={slow}
        >
          {traffic?.responseTimeMs === null
            ? '최근 5분 동안 들어온 요청이 없거나 너무 적습니다'
            : '최근 5분 동안 요청 100개 중 95개가 이 시간 안에 끝났습니다. 목표는 0.3초입니다'}
        </Item>
        <Item name="오류" value={traffic && `${count(traffic.errors)}건`} bad={!!traffic?.errors}>
          최근 24시간. 바로 처리하지 못해 거절한 것은 따로 {count(traffic?.rejected ?? 0)}건
        </Item>
      </dl>

      <p className="text-sm text-mute">
        {fullDay(checkedAt)} {time(checkedAt)}에 확인했습니다. 시간에 따른 변화는 Grafana에서 봅니다.
      </p>
    </>
  )
}

interface ItemProps {
  name: string
  /** 모니터링에서 받지 못한 값은 null */
  value: string | null
  good?: boolean
  bad?: boolean
  children: ReactNode
}

function Item({ name, value, good, bad, children }: ItemProps) {
  const color = value === null ? 'text-mute' : bad ? 'text-coral' : good ? 'text-sea' : ''
  return (
    <div className="border-t border-line pt-3.5">
      <dt className="font-medium text-mute">{name}</dt>
      <dd className={`mt-0.5 text-[32px] leading-tight font-bold tabular-nums ${color}`}>{value ?? '알 수 없음'}</dd>
      <dd className="mt-1.5 text-[15px] text-mute">{value === null ? '모니터링에서 값을 받지 못했습니다' : children}</dd>
    </div>
  )
}
