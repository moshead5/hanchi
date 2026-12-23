import { useEffect, useState } from 'react'
import { api } from '../api/client'
import type { Entry, EntryPage } from '../api/types'
import AccountSelect from '../components/AccountSelect'
import { Alert, Loading, Rows, secondary } from '../components/ui'
import { day, describe, time, won } from '../format'
import { useAccounts } from '../useAccounts'
import { useLoad } from '../useLoad'

export default function History() {
  const { accounts, error, reload, selected, select } = useAccounts()
  return (
    <main className="mx-auto flex w-full max-w-290 flex-col gap-8 px-6 pt-8 pb-12">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <h1 className="text-[34px] leading-tight font-bold">거래 내역</h1>
        {accounts && selected && (
          <AccountSelect id="account" label="계좌" accounts={accounts} value={selected.accountNo} onChange={select} />
        )}
      </div>
      {error && <Alert onRetry={reload}>{error}</Alert>}
      {!accounts && !error && <Loading />}
      {accounts && !selected && <p className="text-mute">아직 계좌가 없습니다. 홈에서 계좌를 만들어 주세요.</p>}
      {selected && <Entries key={selected.accountNo} accountNo={selected.accountNo} />}
    </main>
  )
}

function Entries({ accountNo }: { accountNo: string }) {
  const path = `/api/v1/accounts/${accountNo}/entries?size=20`
  const first = useLoad(() => api<EntryPage>(path), [path])
  const [older, setOlder] = useState<EntryPage[]>([])
  const [more, setMore] = useState({ busy: false, error: '' })
  const [picked, setPicked] = useState<number>()

  useEffect(() => setOlder([]), [first.data])

  if (!first.data) return first.error ? <Alert onRetry={first.reload}>{first.error}</Alert> : <Loading />
  const pages = [first.data, ...older]
  const entries = pages.flatMap((p) => p.entries)
  const last = pages.at(-1)!
  const selected = entries.find((e) => e.entryId === picked) ?? entries[0]
  if (!selected) return <p className="border-t-2 border-ink py-6 text-mute">아직 거래가 없습니다.</p>

  async function loadMore() {
    setMore({ busy: true, error: '' })
    try {
      const page = await api<EntryPage>(`${path}&cursor=${last.nextCursor}`)
      setOlder((old) => [...old, page])
      setMore({ busy: false, error: '' })
    } catch (e) {
      setMore({ busy: false, error: (e as Error).message })
    }
  }

  const head = 'border-b border-[#b9bdc6] px-2 py-2.5 text-sm font-medium whitespace-nowrap text-mute'
  return (
    <div className="flex flex-wrap items-start gap-7">
      <section aria-label="거래 목록" className="min-w-0 flex-[2_1_520px] border-t-2 border-ink pt-3">
        <table className="w-full">
          <thead>
            <tr>
              <th scope="col" className={`${head} text-left`}>일시</th>
              <th scope="col" className={`${head} text-left`}>내용</th>
              <th scope="col" className={`${head} text-right`}>금액, 거래 후 잔액</th>
            </tr>
          </thead>
          <tbody>
            {entries.map((entry) => {
              const { who, type, signed, incoming } = describe(entry)
              const on = entry === selected
              return (
                <tr
                  key={entry.entryId}
                  onClick={() => setPicked(entry.entryId)}
                  className={`cursor-pointer border-b border-line leading-snug ${on ? 'bg-mist' : 'hover:bg-[#eff8fb]'}`}
                >
                  <td className="px-2 text-[15px] whitespace-nowrap text-mute">
                    <span className="block">{day(entry.createdAt)}</span>
                    <span className="block">{time(entry.createdAt)}</span>
                  </td>
                  <td className="px-2">
                    <button type="button" aria-pressed={on} className="min-h-15 w-full py-1.5 text-left">
                      <span className="block font-semibold">{who}</span>
                      <span className="block text-sm wrap-anywhere text-mute">
                        {[type, entry.memo, entry.reversed && '취소됨'].filter(Boolean).join(', ')}
                      </span>
                    </button>
                  </td>
                  <td className="px-2 text-right whitespace-nowrap tabular-nums">
                    <span className={`block font-semibold ${incoming ? 'text-sea' : ''}`}>{signed}</span>
                    <span className="block text-sm text-mute">{won(entry.balanceAfter)}</span>
                  </td>
                </tr>
              )
            })}
          </tbody>
        </table>
        {more.error && <div className="pt-4"><Alert>{more.error}</Alert></div>}
        {last.hasNext && (
          <button type="button" onClick={loadMore} disabled={more.busy} className={`${secondary} mt-4 w-full`}>
            {more.busy ? '불러오는 중' : '이전 거래 더 보기'}
          </button>
        )}
      </section>
      <Receipt entry={selected} />
    </div>
  )
}

function Receipt({ entry }: { entry: Entry }) {
  const { who, type, signed, incoming } = describe(entry)
  return (
    <aside aria-label="거래 상세" aria-live="polite" className="min-w-0 flex-[1_1_320px] bg-mist px-[clamp(14px,2vw,24px)] py-6 lg:sticky lg:top-6">
      <div key={entry.entryId} className="rise">
        <div className="bg-white px-6 pt-6 pb-5">
          <p className="text-[15px] text-mute">{type}</p>
          <h2 className="mt-0.5 text-xl font-semibold">{who}</h2>
          <p className={`mt-2 mb-4.5 text-[clamp(28px,3vw,38px)] leading-tight font-bold tracking-tight wrap-anywhere ${incoming ? 'text-sea' : ''}`}>
            {signed}
          </p>
          <div className="text-[15px]">
            <Rows
              items={[
                ['거래 금액', won(entry.amount - entry.fee)],
                ['수수료', won(entry.fee)],
                ['거래 후 잔액', won(entry.balanceAfter)],
                ['메모', entry.memo || '없음'],
                ['일시', `${day(entry.createdAt)} ${time(entry.createdAt)}`],
                ['거래번호', <span className="text-[13px]">{entry.txNo}</span>],
              ]}
            />
          </div>
          {entry.reversed && (
            <p className="mt-3.5 rounded-sm bg-mist px-3.5 py-3 text-[15px]">
              {incoming
                ? `취소된 송금입니다. 받은 ${won(entry.amount)}을 돌려줬습니다.`
                : `취소된 송금입니다. 수수료를 포함해 ${won(entry.amount)}을 돌려받았습니다.`}
            </p>
          )}
        </div>
        <div aria-hidden="true" className="slip-edge h-3" />
      </div>
    </aside>
  )
}
