import { type FormEvent, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { api, logout, startTrial } from '../api/client'
import type { Account } from '../api/types'
import AccountSelect from '../components/AccountSelect'
import { ChargeForm, useCharge } from '../components/Charge'
import Modal from '../components/Modal'
import { Alert, Loading, primary, secondary } from '../components/ui'
import { won } from '../format'
import { useTrial } from '../session'
import { useAccounts } from '../useAccounts'
import { useOpenAccount } from '../useOpenAccount'

/**
 * 제자리로 넘어간다. 거기서 다시 로그인하거나 카드번호를 넣지 않아도 된다.
 * 새 회원이 다른 화면에 다녀오느라 예매가 끊기지 않게, 계좌 만들기와 충전도 여기서 한다.
 * 제자리가 결제 전에 본인 확인을 하러 보낸 경우(?check=1)에는 확인하고 결제 화면으로 돌아간다고 알린다.
 */
export default function Train() {
  const { accounts, error, selected, select, reload } = useAccounts()
  const { busy, error: openError, open } = useOpenAccount(reload)
  const check = useSearchParams()[0].get('check') === '1'
  return (
    <main className="mx-auto flex w-full max-w-150 flex-col gap-7 px-6 pt-8 pb-12">
      <div className="flex flex-col gap-2">
        <h1 className="text-[34px] leading-tight font-bold">{check ? '본인 확인' : '기차표 예매'}</h1>
        <p className="text-mute">
          {check
            ? '제자리에서 결제하기 전에 한치 회원 본인인지 확인합니다. 확인하면 결제하던 화면으로 돌아갑니다.'
            : '열차 예매 서비스 제자리로 이동합니다. 다시 로그인하지 않아도 되고, 고른 계좌의 체크카드로 결제합니다.'}
        </p>
      </div>
      {error && <Alert onRetry={reload}>{error}</Alert>}
      {!accounts && !error && <Loading />}
      {accounts && !selected && (
        <div className="flex flex-col gap-5">
          <p>결제할 계좌가 필요합니다. 계좌를 만들면 여기서 바로 이어서 예매합니다.</p>
          {openError && <Alert>{openError}</Alert>}
          <button type="button" onClick={open} disabled={busy} className={`${primary} min-h-13 text-[17px]`}>
            {busy ? '만드는 중' : '계좌 만들기'}
          </button>
        </div>
      )}
      {accounts && selected && (
        <Leave key={selected.accountNo} check={check} account={selected} accounts={accounts} select={select} onCharged={reload} />
      )}
    </main>
  )
}

interface LeaveProps {
  check: boolean
  account: Account
  accounts: Account[]
  select: (accountNo: string) => void
  onCharged: () => void
}

function Leave({ check, account, accounts, select, onCharged }: LeaveProps) {
  const trial = !!useTrial()
  const [state, setState] = useState({ busy: false, error: '' })
  const [charging, setCharging] = useState(false)
  const [notice, setNotice] = useState('')
  const charge = useCharge(account.accountNo, (message) => {
    setCharging(false)
    setNotice(message)
    onCharged()
  })

  async function go(event: FormEvent) {
    event.preventDefault()
    setState({ busy: true, error: '' })
    try {
      const { url } = await api<{ url: string }>(`/api/v1/accounts/${account.accountNo}/train-login`, { method: 'POST' })
      window.location.assign(url)
      // 뒤로 가기로 돌아왔을 때 버튼을 다시 누를 수 있어야 한다.
      window.addEventListener('pageshow', () => setState({ busy: false, error: '' }), { once: true })
    } catch (e) {
      setState({ busy: false, error: (e as Error).message })
    }
  }

  function openCharge() {
    setNotice('')
    charge.reset()
    setCharging(true)
  }

  return (
    <>
      <form onSubmit={go} className="flex flex-col gap-5">
        <AccountSelect id="train-account" label="결제할 계좌" accounts={accounts} value={account.accountNo} onChange={select} />
        {account.balance === 0 && <p className="text-mute">잔액이 {won(0)}입니다. 충전해야 기차표를 결제할 수 있습니다.</p>}
        {account.status !== 'FROZEN' && (
          <button type="button" aria-haspopup="dialog" onClick={openCharge} className={secondary}>
            {charge.uncertain ? '충전 확인' : '충전'}
          </button>
        )}
        <span role="status" className="text-[15px] text-sea empty:hidden">
          {notice}
        </span>
        {state.error && <Alert>{state.error}</Alert>}
        <button type="submit" disabled={state.busy} className={`${primary} min-h-13 text-[17px]`}>
          {state.busy ? '이동하는 중' : check ? '확인하고 돌아가기' : '예매하러 가기'}
        </button>
        <ul className="flex flex-col gap-1.5 border-t border-line pt-4 text-[15px] text-mute">
          <li>제자리에는 회원 번호, 이름, 체크카드 번호만 전달합니다.</li>
          <li>결제와 환불은 한치의 거래 내역에 바로 나옵니다.</li>
          {trial && !check && <li>체험에서는 들어갈 때마다 새 승객으로 시작합니다. 지난번에 산 표는 다시 보이지 않습니다.</li>}
        </ul>
      </form>
      {charging && (
        <Modal title="가상 머니 충전" onClose={() => setCharging(false)}>
          <ChargeForm charge={charge} onCancel={() => setCharging(false)} />
        </Modal>
      )}
    </>
  )
}

/** 예매와 결제는 회원만 할 수 있다. 회원으로 바꾸면 이 주소에 그대로 남아 이어서 예매한다. */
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
      <p>회원 계정이 필요합니다. 관리자 계정으로는 예매할 수 없습니다.</p>
      {state.error && <Alert>{state.error}</Alert>}
      <button type="button" onClick={change} disabled={state.busy} className={primary}>
        {trial ? '체험 회원으로 바꾸기' : '로그아웃하고 회원으로 로그인'}
      </button>
    </main>
  )
}
