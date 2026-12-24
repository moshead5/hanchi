import { useRef, useState } from 'react'
import { api, ApiError } from '../api/client'
import type { Entry, EntryPage } from '../api/types'
import { day, describe, time, won } from '../format'
import { useTrial } from '../session'
import { usePages } from '../usePages'
import Modal from './Modal'
import ReasonForm from './ReasonForm'
import { Alert, chip, Loading, Rows, secondary } from './ui'

interface AccountEntriesProps {
  accountNo: string
  /** 이 계좌 주인의 이름 */
  owner: string
  onCanceled: () => void
}

/** 관리자가 보는 계좌 하나의 거래 내역. 송금을 골라 취소할 수 있다. */
export default function AccountEntries({ accountNo, owner, onCanceled }: AccountEntriesProps) {
  const { pages, error, reload, hasNext, loadMore, more } = usePages<EntryPage>(`/api/v1/admin/accounts/${accountNo}/entries?size=10`)
  const trial = !!useTrial()
  const [picked, setPicked] = useState<Entry>()
  const [notice, setNotice] = useState('')

  if (!pages) return error ? <Alert onRetry={reload}>{error}</Alert> : <Loading />
  const entries = pages.flatMap((p) => p.entries)
  return (
    <div className="bg-mist px-4 py-2">
      <p role="status" className="font-semibold text-sea">{notice}</p>
      {error && <Alert onRetry={reload}>{error}</Alert>}
      {!entries.length && <p className="py-3 text-mute">아직 거래가 없습니다.</p>}
      <ul className="divide-y divide-reef">
        {entries.map((entry) => {
          const { who, type, signed, incoming } = describe(entry)
          return (
            <li key={entry.entryId} className="flex flex-wrap items-center justify-between gap-x-4 gap-y-1 py-2.5">
              <div className="min-w-0 flex-[1_1_200px]">
                <p className="font-medium wrap-anywhere">
                  {who} <span className="font-normal text-mute">{entry.memo}</span>
                </p>
                <p className="text-sm text-mute">
                  {day(entry.createdAt)} {time(entry.createdAt)}, {type}
                </p>
              </div>
              <div className="flex grow items-center justify-end gap-4">
                <span className={`font-semibold tabular-nums ${incoming ? 'text-sea' : ''}`}>{signed}</span>
                <span className="flex min-w-24 justify-center max-sm:empty:hidden">
                  {entry.reversed ? (
                    <span className="text-[15px] text-mute">취소됨</span>
                  ) : (
                    entry.txType === 'TRANSFER' && (
                      <button
                        type="button"
                        aria-haspopup="dialog"
                        disabled={trial}
                        aria-label={`${who} ${signed} 송금 취소`}
                        onClick={() => {
                          setNotice('')
                          setPicked(entry)
                        }}
                        className={chip}
                      >
                        송금 취소
                      </button>
                    )
                  )}
                </span>
              </div>
            </li>
          )
        })}
      </ul>
      {more.error && <Alert>{more.error}</Alert>}
      {hasNext && (
        <button type="button" onClick={loadMore} disabled={more.busy} className={`${secondary} my-3 w-full`}>
          {more.busy ? '불러오는 중' : '이전 거래 더 보기'}
        </button>
      )}
      {picked && (
        <CancelTransfer
          entry={picked}
          owner={owner}
          onClose={() => setPicked(undefined)}
          onDone={() => {
            setPicked(undefined)
            setNotice('송금을 취소했습니다')
            reload()
            onCanceled()
          }}
        />
      )}
    </div>
  )
}

interface CancelTransferProps {
  entry: Entry
  owner: string
  onClose: () => void
  onDone: () => void
}

function CancelTransfer({ entry, owner, onClose, onDone }: CancelTransferProps) {
  const uncertain = useRef(false)
  const fee = entry.fee ?? 0
  const sent = entry.side === 'DEBIT'
  const other = entry.counterpartyName ?? ''

  async function cancel(reason: string) {
    try {
      await api(`/api/v1/admin/transactions/${entry.txNo}/reversal`, { method: 'POST', body: { reason } })
    } catch (e) {
      const error = e as ApiError
      // 응답을 못 받은 앞의 요청이 이미 취소한 것이다.
      if (!(uncertain.current && error.code === 'ALREADY_REVERSED')) {
        uncertain.current ||= error.uncertain
        throw e
      }
    }
    onDone()
  }

  return (
    <Modal title="송금 취소하기" onClose={onClose}>
      <ReasonForm submit="송금 취소하기" blocking onSubmit={cancel} onClose={onClose}>
        <p>받은 사람의 계좌에서 돈을 빼서 보낸 사람에게 돌려줍니다. 되돌린 뒤에는 다시 바꿀 수 없습니다.</p>
        <Rows
          items={[
            ['보낸 사람', sent ? owner : other],
            ['받은 사람', sent ? other : owner],
            ['돌려줄 금액', won(entry.amount)],
            ...(fee ? ([['이 중 수수료', won(fee)]] as [string, string][]) : []),
            ['보낸 때', `${day(entry.createdAt)} ${time(entry.createdAt)}`],
            ['거래번호', <span className="text-[13px]">{entry.txNo}</span>],
          ]}
        />
        <p className="text-[15px] text-mute">받은 사람의 잔액이 모자라면 취소할 수 없습니다. 보낸 날에 쓴 송금 한도는 돌아오지 않습니다.</p>
      </ReasonForm>
    </Modal>
  )
}
