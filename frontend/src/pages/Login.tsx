import { type FormEvent, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { login, publicApi, type Session, startTrial } from '../api/client'
import { Logo } from '../components/Layout'
import Sea from '../components/Sea'
import Squid from '../components/Squid'
import { Alert, Field, primary, secondary } from '../components/ui'
import { safePath, withNext } from '../next'

export default function Login({ signup = false }: { signup?: boolean }) {
  const [form, setForm] = useState({ name: '', email: '', password: '' })
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const next = safePath(useSearchParams()[0].get('next'))
  const bind = (key: keyof typeof form) => ({
    id: key,
    required: true,
    value: form[key],
    onChange: (e: { target: { value: string } }) => setForm({ ...form, [key]: e.target.value }),
  })

  async function submit(event: FormEvent) {
    event.preventDefault()
    setBusy(true)
    setError('')
    try {
      if (signup) await publicApi('/api/v1/members', { method: 'POST', body: form })
      await login(form.email, form.password)
    } catch (e) {
      setError((e as Error).message)
      setBusy(false)
    }
  }

  async function look(role: Session['role']) {
    setBusy(true)
    setError('')
    try {
      await startTrial(role)
    } catch (e) {
      setError((e as Error).message)
      setBusy(false)
    }
  }

  const title = signup ? '회원가입' : '로그인'
  return (
    <div className="flex min-h-dvh flex-wrap">
      <Sea
        waves={110}
        seabed
        className="flex min-h-115 min-w-0 flex-[1.25_1_480px] flex-col justify-between gap-6 px-[clamp(28px,4vw,56px)] pt-[clamp(28px,4vw,56px)] pb-19"
      >
        <div className="relative">
          <Logo />
        </div>
        <div className="relative flex items-center justify-center gap-[clamp(16px,4vw,56px)]">
          <Squid className="w-[clamp(130px,19vw,250px)]" />
          <div className="flex min-w-0 flex-[0_1_260px] flex-col gap-3 text-ink">
            <p className="rise rounded-sm bg-peach px-4.5 py-3.5 [animation-delay:.3s]">
              <span className="block text-[15px]">보낸 돈</span>
              <strong className="text-[clamp(20px,2.4vw,30px)] whitespace-nowrap">50,000원</strong>
            </p>
            <p className="rise rounded-sm bg-white px-4.5 py-3.5 [animation-delay:.6s]">
              <span className="block text-[15px]">받은 돈</span>
              <strong className="text-[clamp(20px,2.4vw,30px)] whitespace-nowrap">50,000원</strong>
            </p>
            <p className="rise text-[17px] font-semibold text-white [animation-delay:.9s]">차이 0원</p>
          </div>
        </div>
        <h1 className="relative text-[clamp(34px,4vw,52px)] leading-[1.2] font-bold tracking-tight">
          한 치의 오차도 없는
          <br />
          송금과 정산
        </h1>
      </Sea>
      <main className="flex min-w-0 flex-[1_1_380px] flex-col items-center justify-center px-6 py-12">
        <form onSubmit={submit} className="rise flex w-full max-w-95 flex-col gap-5">
          <h2 className="text-3xl font-bold">{title}</h2>
          {signup && <Field label="이름" autoComplete="name" minLength={2} maxLength={50} {...bind('name')} />}
          <Field label="이메일" type="email" autoComplete="username" maxLength={100} {...bind('email')} />
          <Field
            label="비밀번호"
            type="password"
            autoComplete={signup ? 'new-password' : 'current-password'}
            hint={signup ? '영문과 숫자를 포함한 8~64자' : undefined}
            {...bind('password')}
          />
          {error && <Alert>{error}</Alert>}
          <button type="submit" disabled={busy} className={`${primary} min-h-13 text-[17px]`}>
            {busy ? '확인하는 중' : signup ? '가입하고 시작하기' : '로그인'}
          </button>
          <p className="text-[15px] text-mute">
            {signup ? '이미 가입했나요? ' : '처음이신가요? '}
            <Link to={withNext(signup ? '/login' : '/signup', next)} className="font-semibold text-sea">
              {signup ? '로그인' : '회원가입'}
            </Link>
          </p>
          {!signup && (
            <section aria-labelledby="trial" className="flex flex-col gap-3 border-t border-line pt-5">
              <h3 id="trial" className="font-semibold">가입하지 않고 써 보기</h3>
              <button type="button" onClick={() => look('MEMBER')} disabled={busy} className={secondary}>
                체험 계정으로 둘러보기
              </button>
              <button type="button" onClick={() => look('ADMIN')} disabled={busy} className={secondary}>
                관리자 화면 둘러보기 (보기만)
              </button>
            </section>
          )}
          <p className="border-t border-line pt-5 text-sm text-mute">
            가상 머니를 쓰는 학습용 프로젝트입니다. 실제 돈은 오가지 않습니다.
          </p>
        </form>
      </main>
    </div>
  )
}
