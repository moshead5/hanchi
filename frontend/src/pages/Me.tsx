import { type FormEvent, type ReactNode, useState } from 'react'
import { api, ApiError, changePassword } from '../api/client'
import type { Me as MyInfo } from '../api/types'
import { useMe } from '../components/Layout'
import Modal from '../components/Modal'
import Sea from '../components/Sea'
import Squid from '../components/Squid'
import { Alert, Field, Loading, primary, secondary } from '../components/ui'
import { fullDay } from '../format'
import { useTrial } from '../session'

// 서버의 비밀번호 규칙과 같다.
const PASSWORD = /^(?=.*[A-Za-z])(?=.*[0-9])[\x21-\x7E]{8,64}$/

export default function Me() {
  const { data: me, error, reload } = useMe()
  const trial = !!useTrial()
  const [panel, setPanel] = useState<'name' | 'password'>()
  // 알림은 새 이름과 함께 보이도록, 다시 불러온 뒤에 띄운다.
  const [notice, setNotice] = useState<{ message: string; before: MyInfo }>()

  if (!me) {
    return (
      <main className="mx-auto w-full max-w-290 px-6 pt-8 pb-12">
        {error ? <Alert onRetry={reload}>{error}</Alert> : <Loading />}
      </main>
    )
  }

  const show = (next: typeof panel) => {
    setNotice(undefined)
    setPanel(next)
  }
  const close = () => setPanel(undefined)
  const done = (message: string) => {
    close()
    setNotice({ message, before: me })
    reload()
  }

  return (
    <main>
      <Sea waves={70}>
        <div className="relative mx-auto flex max-w-290 items-center justify-between gap-6 px-6 pt-8 pb-12">
          <div className="min-w-0">
            <h1 className="text-[17px] font-medium text-foam">마이페이지</h1>
            <p className="mt-1.5 text-[clamp(32px,5vw,56px)] leading-[1.15] font-bold tracking-tight wrap-anywhere">
              {me.name}
            </p>
            <p className="mt-2 text-foam">{fullDay(me.createdAt)}에 가입</p>
          </div>
          <Squid className="w-18 sm:mr-[8%]" />
        </div>
      </Sea>

      <div className="mx-auto flex max-w-290 flex-col gap-5 px-6 pt-8 pb-12">
        {error && <Alert onRetry={reload}>{error}</Alert>}
        <section className="border-t-2 border-ink pt-4.5">
          <div className="mb-2.5 flex flex-wrap items-center justify-between gap-x-4">
            <h2 className="text-xl font-semibold">내 정보</h2>
            <p role="status" className="font-medium text-sea">
              {notice && notice.before !== me && notice.message}
            </p>
          </div>
          <dl>
            <Row name="이름" action="이름 바꾸기" disabled={trial} onAction={() => show('name')}>
              {me.name}
            </Row>
            <Row name="이메일" note="로그인할 때 쓰는 아이디라 바꿀 수 없습니다.">
              {me.email}
            </Row>
            <Row name="비밀번호" action="비밀번호 바꾸기" disabled={trial} onAction={() => show('password')}>
              <span aria-label="보이지 않음">••••••••</span>
            </Row>
          </dl>
        </section>
      </div>

      {panel === 'name' && (
        <Modal title="이름 바꾸기" onClose={close}>
          <NameForm name={me.name} onDone={done} onCancel={close} />
        </Modal>
      )}
      {panel === 'password' && (
        <Modal title="비밀번호 바꾸기" onClose={close}>
          <PasswordForm email={me.email} onDone={done} onCancel={close} />
        </Modal>
      )}
    </main>
  )
}

interface RowProps {
  name: string
  note?: string
  action?: string
  disabled?: boolean
  onAction?: () => void
  children: ReactNode
}

function Row({ name, note, action, disabled, onAction, children }: RowProps) {
  return (
    <div className="flex min-h-19 flex-wrap items-center gap-x-6 gap-y-1 border-t border-line py-3">
      <dt className="w-24 text-mute max-sm:w-full">{name}</dt>
      <dd className="flex min-w-0 grow basis-0 flex-wrap items-center justify-between gap-x-6 gap-y-2">
        <span className="min-w-0">
          <span className="block text-[17px] font-semibold wrap-anywhere">{children}</span>
          {note && <span className="block text-sm text-mute">{note}</span>}
        </span>
        {action && (
          <button type="button" aria-haspopup="dialog" disabled={disabled} onClick={onAction} className={`${secondary} !min-h-11 !px-4`}>
            {action}
          </button>
        )}
      </dd>
    </div>
  )
}

interface FormProps {
  onDone: (message: string) => void
  onCancel: () => void
}

function NameForm({ name, onDone, onCancel }: FormProps & { name: string }) {
  const [value, setValue] = useState(name)
  const { busy, error, submit } = useSubmit(async () => {
    await api('/api/v1/members/me', { method: 'PATCH', body: { name: value } })
    onDone('이름을 바꿨습니다')
  })
  const next = value.trim()
  return (
    <form onSubmit={submit} className="flex flex-col gap-4">
      <Field
        id="name"
        label="새 이름"
        autoComplete="name"
        maxLength={50}
        required
        hint="2~50자. 지난 거래 내역에는 거래 당시 이름이 그대로 남습니다."
        value={value}
        onChange={(e) => setValue(e.target.value)}
      />
      {error && <Alert>{error}</Alert>}
      <Buttons busy={busy} disabled={next.length < 2 || next === name} onCancel={onCancel} />
    </form>
  )
}

function PasswordForm({ email, onDone, onCancel }: FormProps & { email: string }) {
  const [form, setForm] = useState({ current: '', next: '', again: '' })
  const { busy, error, submit } = useSubmit(async () => {
    try {
      await changePassword(form.current, form.next)
    } catch (e) {
      if (e instanceof ApiError && e.uncertain && e.status !== 503) {
        throw new Error('비밀번호가 바뀌었는지 확인하지 못했습니다. 로그아웃한 뒤 새 비밀번호로 로그인해 보세요.')
      }
      throw e
    }
    onDone('비밀번호를 바꿨습니다')
  })
  const bind = (key: keyof typeof form) => ({
    id: `password-${key}`,
    type: 'password',
    required: true,
    value: form[key],
    onChange: (e: { target: { value: string } }) => setForm({ ...form, [key]: e.target.value }),
  })
  const invalid = form.next !== '' && !PASSWORD.test(form.next)
  const same = form.next !== '' && form.next === form.current
  const different = form.again !== '' && form.again !== form.next

  return (
    <form onSubmit={submit} className="flex flex-col gap-4">
      {/* 비밀번호 관리자가 어느 계정의 비밀번호인지 알 수 있게 한다. */}
      <input type="email" name="email" autoComplete="username" value={email} readOnly hidden />
      {/* 본인 확인용이라 저장된 비밀번호가 채워지면 안 된다. 크롬은 다른 칸에 new-password가 있어야 off를 따른다. */}
      <Field label="지금 비밀번호" autoComplete="off" {...bind('current')} />
      <Field
        label="새 비밀번호"
        autoComplete="new-password"
        maxLength={64}
        error={invalid || same}
        hint={same ? '지금 비밀번호와 다르게 입력해 주세요.' : '영문과 숫자를 포함한 8~64자. 공백과 한글은 쓸 수 없습니다.'}
        {...bind('next')}
      />
      <Field
        label="새 비밀번호 확인"
        autoComplete="new-password"
        maxLength={64}
        error={different}
        hint={different && '새 비밀번호와 다릅니다.'}
        {...bind('again')}
      />
      <p className="text-[15px] text-mute">바꾸면 다른 기기에서는 최대 15분 안에 로그아웃됩니다.</p>
      {error && <Alert>{error}</Alert>}
      <Buttons
        busy={busy}
        disabled={!form.current || !form.next || invalid || same || form.again !== form.next}
        onCancel={onCancel}
      />
    </form>
  )
}

function useSubmit(send: () => Promise<void>) {
  const [state, setState] = useState({ busy: false, error: '' })
  async function submit(event: FormEvent) {
    event.preventDefault()
    setState({ busy: true, error: '' })
    try {
      await send()
    } catch (e) {
      setState({ busy: false, error: (e as Error).message })
    }
  }
  return { ...state, submit }
}

function Buttons({ busy, disabled, onCancel }: { busy: boolean; disabled: boolean; onCancel: () => void }) {
  return (
    <div className="flex flex-wrap gap-2.5">
      <button type="submit" disabled={busy || disabled} className={primary}>
        {busy ? '저장하는 중' : '저장'}
      </button>
      <button type="button" onClick={onCancel} className={secondary}>
        취소
      </button>
    </div>
  )
}
