import { useState } from 'react'
import { api, ApiError } from '../api/client'
import type { Card } from '../api/types'
import { accountNo as grouped } from '../format'
import { useTrial } from '../session'
import { useLoad } from '../useLoad'
import Modal from './Modal'
import { Alert, chip, Loading, primary, secondary } from './ui'

/** 계좌에 딸린 체크카드. 가맹점에서 번호를 넣으면 이 계좌에서 돈이 나간다. */
export default function CardPanel({ accountNo }: { accountNo: string }) {
  const path = `/api/v1/accounts/${accountNo}/card`
  const { data, error, reload } = useLoad(
    () =>
      api<Card>(path).catch((e) => {
        if (e instanceof ApiError && e.code === 'CARD_NOT_FOUND') return null
        throw e
      }),
    [path],
  )
  const trial = !!useTrial()
  const [renewing, setRenewing] = useState(false)
  const [state, setState] = useState({ busy: false, error: '', notice: '' })

  async function change(notice: string, suffix: string, method: string, body?: unknown) {
    setState({ busy: true, error: '', notice: '' })
    try {
      await api(path + suffix, { method, body })
      setState({ busy: false, error: '', notice })
      setRenewing(false)
      reload()
    } catch (e) {
      setState({ busy: false, error: (e as Error).message, notice: '' })
    }
  }

  const frozen = data?.status === 'FROZEN'
  return (
    <section className="flex flex-col gap-3 border-t-2 border-ink pt-4.5">
      <h2 className="text-xl font-semibold">체크카드</h2>
      {data === undefined && (error ? <Alert onRetry={reload}>{error}</Alert> : <Loading />)}
      {data === null && (
        <>
          <p className="text-mute">카드번호로 결제하면 이 계좌에서 바로 돈이 나갑니다.</p>
          <button type="button" onClick={() => change('카드를 만들었습니다', '', 'POST')} disabled={state.busy} className={secondary}>
            {state.busy ? '만드는 중' : '카드 만들기'}
          </button>
        </>
      )}
      {data && (
        <>
          <div className={`px-5 py-4.5 text-white ${frozen ? 'bg-mute' : 'bg-deep'}`}>
            <p className="text-sm">{frozen ? '정지된 카드' : '한치 체크카드'}</p>
            <p className="mt-2 text-xl font-semibold whitespace-nowrap tabular-nums">{grouped(data.cardNo)}</p>
          </div>
          <p className="text-sm text-mute">번호만 알면 결제할 수 있으니 다른 사람에게 알려 주지 마세요. 가상 머니만 나갑니다.</p>
          <div className="flex flex-wrap gap-2.5">
            <button
              type="button"
              disabled={trial || state.busy}
              onClick={() =>
                change(frozen ? '카드를 다시 쓸 수 있습니다' : '카드를 정지했습니다', '/status', 'PATCH', {
                  status: frozen ? 'ACTIVE' : 'FROZEN',
                })
              }
              className={chip}
            >
              {frozen ? '정지 풀기' : '카드 정지'}
            </button>
            <button
              type="button"
              aria-haspopup="dialog"
              disabled={trial || state.busy}
              onClick={() => {
                setState({ busy: false, error: '', notice: '' })
                setRenewing(true)
              }}
              className={chip}
            >
              번호 바꾸기
            </button>
          </div>
        </>
      )}
      <p role="status" className="text-[15px] font-semibold text-sea empty:hidden">{state.notice}</p>
      {state.error && !renewing && <Alert>{state.error}</Alert>}
      {renewing && (
        <Modal title="카드번호 바꾸기" onClose={() => setRenewing(false)}>
          <p>지금 번호로는 바로 결제할 수 없게 됩니다. 이미 결제한 것은 그대로고, 환불받을 돈도 이 계좌로 들어옵니다.</p>
          {state.error && <Alert>{state.error}</Alert>}
          <div className="flex flex-wrap gap-2.5">
            <button type="button" disabled={state.busy} onClick={() => change('번호를 바꿨습니다', '/reissue', 'POST')} className={primary}>
              {state.busy ? '바꾸는 중' : '번호 바꾸기'}
            </button>
            <button type="button" onClick={() => setRenewing(false)} className={secondary}>
              닫기
            </button>
          </div>
        </Modal>
      )}
    </section>
  )
}
