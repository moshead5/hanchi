import { type FormEvent, useState } from 'react'
import { Link } from 'react-router-dom'
import { api, logout, startTrial } from '../api/client'
import AccountSelect from '../components/AccountSelect'
import { Alert, Loading, primary } from '../components/ui'
import { won } from '../format'
import { useTrial } from '../session'
import { useAccounts } from '../useAccounts'

/** 제자리로 넘어간다. 거기서 다시 로그인하거나 카드번호를 넣지 않아도 된다. */
export default function Train() {
  const { accounts, error, selected, select, reload } = useAccounts()
  const trial = !!useTrial()
  const [state, setState] = useState({ busy: false, error: '' })

  async function go(event: FormEvent) {
    event.preventDefault()
    if (!selected) return
    setState({ busy: true, error: '' })
    try {
      const { url } = await api<{ url: string }>(`/api/v1/accounts/${selected.accountNo}/train-login`, { method: 'POST' })
      window.location.assign(url)
      // 뒤로 가기로 돌아왔을 때 버튼을 다시 누를 수 있어야 한다.
      window.addEventListener('pageshow', () => setState({ busy: false, error: '' }), { once: true })
    } catch (e) {
      setState({ busy: false, error: (e as Error).message })
    }
  }

  return (
    <main className="mx-auto flex w-full max-w-150 flex-col gap-7 px-6 pt-8 pb-12">
      <div className="flex flex-col gap-2">
        <h1 className="text-[34px] leading-tight font-bold">기차표 예매</h1>
        <p className="text-mute">
          열차 예매 서비스 제자리로 이동합니다. 다시 로그인하지 않아도 되고, 고른 계좌의 체크카드로 결제합니다.
        </p>
      </div>
      {error && <Alert onRetry={reload}>{error}</Alert>}
      {!accounts && !error && <Loading />}
      {accounts && !selected && (
        <p>
          결제할 계좌가 없습니다.{' '}
          <Link to="/" className="font-semibold text-sea underline underline-offset-4">
            홈에서 계좌 만들기
          </Link>
        </p>
      )}
      {accounts && selected && (
        <form onSubmit={go} className="flex flex-col gap-5">
          <AccountSelect id="train-account" label="결제할 계좌" accounts={accounts} value={selected.accountNo} onChange={select} />
          {selected.balance === 0 && <p className="text-mute">잔액이 {won(0)}입니다. 홈에서 충전한 뒤에 결제할 수 있습니다.</p>}
          {state.error && <Alert>{state.error}</Alert>}
          <button type="submit" disabled={state.busy} className={`${primary} min-h-13 text-[17px]`}>
            {state.busy ? '이동하는 중' : '예매하러 가기'}
          </button>
          <ul className="flex flex-col gap-1.5 border-t border-line pt-4 text-[15px] text-mute">
            <li>제자리에는 회원 번호, 이름, 체크카드 번호만 전달합니다.</li>
            <li>결제와 환불은 한치의 거래 내역에 바로 나옵니다.</li>
            {trial && <li>체험에서는 들어갈 때마다 새 승객으로 시작합니다. 지난번에 산 표는 다시 보이지 않습니다.</li>}
          </ul>
        </form>
      )}
    </main>
  )
}

/** 관리자 계정에는 계좌가 없어 예매할 수 없다. 회원으로 바꾸면 이 주소에 그대로 남아 이어서 예매한다. */
export function TrainForAdmin({ trial }: { trial: boolean }) {
  const [state, setState] = useState({ busy: false, error: '' })

  async function change() {
    setState({ busy: true, error: '' })
    try {
      await (trial ? startTrial('MEMBER') : logout())
    } catch (e) {
      setState({ busy: false, error: (e as Error).message })
    }
  }

  return (
    <main className="mx-auto flex w-full max-w-150 flex-col items-start gap-5 px-6 pt-8 pb-12">
      <h1 className="text-[34px] leading-tight font-bold">기차표 예매</h1>
      <p>회원 계정이 필요합니다. 관리자 계정에는 결제할 계좌가 없습니다.</p>
      {state.error && <Alert>{state.error}</Alert>}
      <button type="button" onClick={change} disabled={state.busy} className={primary}>
        {trial ? '체험 회원으로 바꾸기' : '로그아웃하고 회원으로 로그인'}
      </button>
    </main>
  )
}
