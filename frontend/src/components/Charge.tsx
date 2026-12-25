import { type FormEvent, useState } from 'react'
import { api, ApiError } from '../api/client'
import { shortWon, won } from '../format'
import AmountInput, { FormButtons } from './AmountInput'
import { Alert } from './ui'

const MAX_CHARGE = 1_000_000

/** 창을 닫아도 결과를 모르는 충전이 이어지도록 상태를 창 밖에 둔다. 새 키로 다시 보내면 두 번 충전될 수 있다. */
export function useCharge(accountNo: string, onDone: (message: string) => void) {
  const [amount, setAmount] = useState(0)
  const [key, setKey] = useState(() => crypto.randomUUID())
  const [busy, setBusy] = useState(false)
  const [failure, setFailure] = useState<ApiError>()
  const uncertain = failure?.uncertain ?? false

  // 결과를 모르는 동안에는 금액을 바꾸지 못하게 해, 같은 키로만 다시 보낸다.
  const change = (next: number) => {
    if (uncertain || busy) return
    setAmount(next)
    setKey(crypto.randomUUID())
    setFailure(undefined)
  }

  async function submit(event: FormEvent) {
    event.preventDefault()
    setBusy(true)
    try {
      await api('/api/v1/charges', { method: 'POST', body: { accountNo, amount }, headers: { 'Idempotency-Key': key } })
      setAmount(0)
      setKey(crypto.randomUUID())
      setFailure(undefined)
      onDone(`${won(amount)}을 충전했습니다`)
    } catch (e) {
      setFailure(e as ApiError)
      if (!(e as ApiError).uncertain) setKey(crypto.randomUUID())
    }
    setBusy(false)
  }

  return { amount, busy, failure, uncertain, change, submit, reset: () => change(0) }
}

export function ChargeForm({ charge, onCancel }: { charge: ReturnType<typeof useCharge>; onCancel: () => void }) {
  const { amount, busy, failure, uncertain, change, submit } = charge
  const over = amount > MAX_CHARGE
  return (
    <form onSubmit={submit} className="flex flex-col gap-4">
      <AmountInput
        id="charge"
        label="충전할 금액"
        amount={amount}
        onChange={change}
        error={over}
        hint={over ? `한 번에 ${won(MAX_CHARGE)}까지 충전할 수 있습니다.` : `한 번에 최대 ${won(MAX_CHARGE)}. 실제 결제는 일어나지 않습니다.`}
        picks={[10_000, 100_000, 1_000_000].map((n) => [`+${shortWon(n)}`, () => change(amount + n)])}
      />
      {failure && !busy && (
        <Alert>{uncertain ? '충전 결과를 확인하지 못했습니다. 다시 눌러도 한 번만 충전됩니다.' : failure.message}</Alert>
      )}
      <FormButtons submit={busy ? '충전하는 중' : uncertain ? '다시 확인' : '충전하기'} disabled={busy || !amount || over} onCancel={onCancel} />
    </form>
  )
}
