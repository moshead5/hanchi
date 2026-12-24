import { type FormEvent, type ReactNode, useState } from 'react'
import { ApiError } from '../api/client'
import { Alert, Field, primary, secondary } from './ui'

interface ReasonFormProps {
  submit: string
  /** 회원에게 불리한 일이면 버튼을 붉게 한다. */
  blocking?: boolean
  onSubmit: (reason: string) => Promise<void>
  onClose: () => void
  children: ReactNode
}

/** 관리자가 이유를 적고 실행하는 창의 내용. 성공하면 onSubmit이 창을 닫는다. */
export default function ReasonForm({ submit, blocking, onSubmit, onClose, children }: ReasonFormProps) {
  const [reason, setReason] = useState('')
  const [state, setState] = useState({ busy: false, error: '' })

  async function run(event: FormEvent) {
    event.preventDefault()
    setState({ busy: true, error: '' })
    try {
      await onSubmit(reason.trim())
    } catch (e) {
      const unknown = e instanceof ApiError && e.uncertain && e.status !== 503
      setState({
        busy: false,
        error: unknown ? '처리됐는지 확인하지 못했습니다. 다시 눌러도 한 번만 처리됩니다.' : (e as Error).message,
      })
    }
  }

  return (
    <form onSubmit={run} className="flex flex-col gap-4">
      {children}
      <Field id="reason" label="이유" maxLength={200} autoComplete="off" required hint="관리 기록에 남습니다. 200자까지 쓸 수 있습니다." value={reason} onChange={(e) => setReason(e.target.value)} />
      {state.error && <Alert>{state.error}</Alert>}
      <div className="flex flex-wrap gap-2.5">
        <button type="submit" disabled={state.busy || !reason.trim()} className={`${primary} ${blocking ? '!bg-coral' : ''}`}>
          {state.busy ? '처리하는 중' : submit}
        </button>
        <button type="button" onClick={onClose} className={secondary}>
          닫기
        </button>
      </div>
    </form>
  )
}
