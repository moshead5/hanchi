import { useState } from 'react'
import { Link, useLocation, useNavigate } from 'react-router-dom'
import { type Session, startTrial } from '../api/client'
import { withNext } from '../next'

/** 체험 중에 화면 위에 늘 보이는 안내. 회원 화면과 관리자 화면을 오갈 수 있다. */
export default function TrialBar({ role }: { role: Session['role'] }) {
  const [state, setState] = useState({ busy: false, error: '' })
  const navigate = useNavigate()
  const { pathname } = useLocation()
  const admin = role === 'ADMIN'

  async function change() {
    setState({ busy: true, error: '' })
    try {
      await startTrial(admin ? 'MEMBER' : 'ADMIN')
      navigate('/')
    } catch (e) {
      setState({ busy: false, error: (e as Error).message })
    }
  }

  const link = 'inline-flex min-h-11 items-center font-semibold text-sea underline-offset-4 hover:underline'
  return (
    <aside aria-label="체험 안내" className="shrink-0 border-b border-line bg-mist">
      <div className="mx-auto flex max-w-290 flex-wrap items-center gap-x-5 px-6 py-1 text-[15px]">
        <p className="min-w-0 flex-[1_1_360px] py-1.5">
          <strong className="font-semibold">체험 중입니다.</strong>{' '}
          {admin
            ? '보기만 할 수 있어 바꾸는 버튼은 눌리지 않습니다. 회원은 체험용 회원만 보입니다.'
            : '충전과 송금, 기차표 예매를 해 볼 수 있습니다. 여러 사람이 함께 쓰므로 메모에 개인정보를 적지 마세요.'}
          {state.error && <span role="alert" className="block text-danger">{state.error}</span>}
        </p>
        <button type="button" onClick={change} disabled={state.busy} className={link}>
          {admin ? '회원 화면 보기' : '관리자 화면 보기'}
        </button>
        <Link to={withNext('/signup', pathname)} className={link}>
          회원가입
        </Link>
      </div>
    </aside>
  )
}
