// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter, useLocation } from 'react-router-dom'
import { afterEach, beforeEach, expect, test, vi } from 'vitest'
import { logout } from './api/client'
import App from './App'

const token = (role: string) => `x.${btoa(JSON.stringify({ role }))}.x`
let requests: string[] = []
let accounts: { accountNo: string; balance: number; status: string }[] = []

/** 서버 대신 답한다. 이메일이 admin으로 시작하면 관리자다. */
async function answer(input: string | URL | Request, init?: RequestInit) {
  const path = String(input)
  requests.push(path)
  const body = init?.body ? JSON.parse(String(init.body)) : {}
  const json = (data: unknown) => new Response(JSON.stringify(data))
  if (path === '/api/v1/auth/login') {
    return json({ accessToken: token(body.email.startsWith('admin') ? 'ADMIN' : 'USER'), refreshToken: 'r' })
  }
  if (path === '/api/v1/auth/trial') return json({ accessToken: token(body.role === 'ADMIN' ? 'TRIAL_ADMIN' : 'TRIAL'), receiverAccountNo: null })
  if (path === '/api/v1/train') return json({ enabled: true })
  if (path === '/api/v1/accounts') {
    if (init?.method !== 'POST') return json({ accounts })
    accounts = [{ accountNo: '110000000001', balance: 0, status: 'ACTIVE' }]
    return json(accounts[0])
  }
  if (path === '/api/v1/charges') accounts = accounts.map((a) => ({ ...a, balance: a.balance + body.amount }))
  return json({})
}

function Where() {
  const { pathname, search } = useLocation()
  return <output data-testid="where">{pathname + search}</output>
}

const open = (path: string) =>
  render(
    <MemoryRouter initialEntries={[path]}>
      <App />
      <Where />
    </MemoryRouter>,
  )
const where = () => screen.getByTestId('where').textContent
const type = (label: string, value: string) => fireEvent.change(screen.getByLabelText(label), { target: { value } })
const press = (name: string) => fireEvent.click(screen.getByRole('button', { name }))
const trainPage = () => screen.findByText(/열차 예매 서비스 제자리로 이동합니다/)

function signIn(email: string) {
  type('이메일', email)
  type('비밀번호', 'password1')
  press('로그인')
}

// jsdom에는 창을 여닫는 기능이 없다.
HTMLDialogElement.prototype.showModal = function () {
  this.open = true
}
HTMLDialogElement.prototype.close = function () {
  this.open = false
}

beforeEach(() => {
  requests = []
  accounts = []
  vi.stubGlobal('fetch', answer)
})
afterEach(async () => {
  cleanup()
  await logout()
  vi.unstubAllGlobals()
})

test('로그인하지 않고 기차표에 오면 로그인한 뒤 기차표로 돌아간다', async () => {
  open('/train')
  expect(where()).toBe('/login?next=%2Ftrain')
  signIn('member@test.com')
  await trainPage()
  expect(where()).toBe('/train')
})

test('회원가입으로 옮겨 가도 가입한 뒤 기차표로 돌아간다', async () => {
  open('/train')
  fireEvent.click(screen.getByRole('link', { name: '회원가입' }))
  type('이름', '홍길동')
  type('이메일', 'new@test.com')
  fireEvent.change(document.getElementById('password')!, { target: { value: 'password1' } })
  press('가입하고 시작하기')
  await trainPage()
  expect(requests).toContain('/api/v1/members')
})

test('계좌가 없는 새 회원은 기차표 화면에서 계좌를 만들고 충전해 이어간다', async () => {
  open('/train')
  signIn('new@test.com')
  fireEvent.click(await screen.findByRole('button', { name: '계좌 만들기' }))
  fireEvent.click(await screen.findByRole('button', { name: '충전' }))
  type('충전할 금액', '100000')
  press('충전하기')
  await screen.findByText('100,000원을 충전했습니다')
  await screen.findByRole('option', { name: /100,000원/ })
  expect(where()).toBe('/train')
  screen.getByRole('button', { name: '예매하러 가기' })
})

test('체험을 시작해도 기차표로 돌아간다', async () => {
  open('/train')
  press('체험 계정으로 둘러보기')
  await trainPage()
})

test('제자리가 본인 확인을 하러 보내면 로그인한 뒤에도 확인하는 화면이 나온다', async () => {
  accounts = [{ accountNo: '110000000001', balance: 0, status: 'ACTIVE' }]
  open('/train?check=1')
  press('체험 계정으로 둘러보기')
  await screen.findByRole('heading', { name: '본인 확인' })
  await screen.findByRole('button', { name: '확인하고 돌아가기' })
  expect(screen.queryByText(/새 승객으로 시작/)).toBeNull()
})

test('다른 사이트 주소는 받지 않고 홈으로 간다', async () => {
  open('/login?next=%2F%5Cevil.test')
  signIn('member@test.com')
  await vi.waitFor(() => expect(where()).toBe('/'))
})

test('관리자에게는 회원 계정이 필요하다고 알리고, 회원으로 로그인하면 이어진다', async () => {
  open('/train')
  signIn('admin@test.com')
  await screen.findByText(/회원 계정이 필요합니다/)
  press('로그아웃하고 회원으로 로그인')
  await screen.findByRole('button', { name: '로그인' })
  expect(where()).toBe('/login?next=%2Ftrain')
  signIn('member@test.com')
  await trainPage()
})

test('체험 관리자는 체험 회원으로 바꿔 바로 이어간다', async () => {
  open('/train')
  press('관리자 화면 둘러보기 (보기만)')
  await screen.findByText(/회원 계정이 필요합니다/)
  press('체험 회원으로 바꾸기')
  await trainPage()
})

test('스스로 로그아웃하면 다음 로그인은 홈에서 시작한다', async () => {
  open('/train')
  signIn('member@test.com')
  await trainPage()
  press('로그아웃')
  await screen.findByRole('button', { name: '로그인' })
  await vi.waitFor(() => expect(where()).toBe('/login'))
})
