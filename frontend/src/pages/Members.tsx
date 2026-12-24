import { useEffect, useRef, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { api } from '../api/client'
import type { AccountStatus, MemberDetail, MemberPage, MemberStatus } from '../api/types'
import AccountEntries from '../components/AccountEntries'
import AdminTitle from '../components/AdminTitle'
import AuditList from '../components/AuditList'
import Modal from '../components/Modal'
import ReasonForm from '../components/ReasonForm'
import Split, { reveal, splitItem } from '../components/Split'
import { Alert, chip, Field, Loading, Rows, secondary } from '../components/ui'
import { accountNo, fullDay, won } from '../format'
import { useTrial } from '../session'
import { useLoad } from '../useLoad'
import { usePages } from '../usePages'

const FILTERS: [string, '' | MemberStatus][] = [
  ['전체', ''],
  ['정상', 'ACTIVE'],
  ['잠김', 'LOCKED'],
]

export default function Members() {
  const [params, setParams] = useSearchParams()
  const [typed, setTyped] = useState('')
  const [keyword, setKeyword] = useState('')
  const [status, setStatus] = useState<'' | MemberStatus>('')
  // 이 화면에서 바꾼 상태. 목록을 처음부터 다시 불러오지 않고 덮어쓴다.
  const [changed, setChanged] = useState<Record<number, MemberStatus>>({})
  const detail = useRef<HTMLElement>(null)

  useEffect(() => {
    const timer = setTimeout(() => setKeyword(typed.trim()), 300)
    return () => clearTimeout(timer)
  }, [typed])

  const query = new URLSearchParams({ size: '20', ...(keyword && { keyword }), ...(status && { status }) })
  const { pages, error, reload, hasNext, loadMore, more } = usePages<MemberPage>(`/api/v1/admin/members?${query}`)
  const members = pages?.flatMap((p) => p.members) ?? []
  const selected = Number(params.get('member')) || members[0]?.memberId

  const select = (memberId: number) => setParams({ member: String(memberId) }, { replace: true })

  function pick(memberId: number) {
    select(memberId)
    reveal(detail.current)
  }

  return (
    <>
      <AdminTitle title="회원 관리" about="회원과 계좌를 확인하고, 문제가 있으면 잠그거나 정지하고, 잘못된 송금을 취소합니다. 바꾼 내용은 관리 기록에 남습니다." />
      <Split
        listLabel="회원 목록"
        detailLabel="회원 상세"
        detailRef={detail}
        top={
          <>
            <Field id="q" type="search" label="이름이나 이메일로 찾기" placeholder="예: 김한치" maxLength={100} value={typed} onChange={(e) => setTyped(e.target.value)} />
            <div role="group" aria-label="상태" className="mt-3 mb-4 flex gap-2">
              {FILTERS.map(([name, value]) => (
                <button
                  key={name}
                  type="button"
                  aria-pressed={status === value}
                  onClick={() => setStatus(value)}
                  className={`${chip} aria-pressed:border-sea aria-pressed:bg-sea aria-pressed:text-white`}
                >
                  {name}
                </button>
              ))}
            </div>
          </>
        }
        list={
          <>
            {error && <Alert onRetry={reload}>{error}</Alert>}
            {!pages && !error && <Loading />}
            {pages && !members.length && (
              <p className="border-t-2 border-ink py-4 text-mute">
                {keyword || status ? '맞는 회원이 없습니다. 검색어나 상태를 바꿔 보세요.' : '아직 회원이 없습니다.'}
              </p>
            )}
            {members.length > 0 && (
              <ul className="border-t-2 border-ink">
                {members.map((m) => {
                  const on = m.memberId === selected
                  const locked = (changed[m.memberId] ?? m.status) === 'LOCKED'
                  const sub = on ? 'text-foam' : 'text-mute'
                  return (
                    <li key={m.memberId} className="border-b border-reef">
                      <button
                        type="button"
                        aria-current={on}
                        onClick={() => pick(m.memberId)}
                        className={`${splitItem} grid grid-cols-[minmax(0,1fr)_auto] content-center items-baseline gap-x-3`}
                      >
                        <span className="font-medium wrap-anywhere">
                          {m.name}
                          {m.role === 'ADMIN' && <span className={`ml-2 text-[13px] ${sub}`}>관리자</span>}
                          {locked && <span className={`ml-2 text-[13px] font-bold ${on ? 'text-peach' : 'text-[#b04409]'}`}>잠김</span>}
                        </span>
                        <span className="text-[15px] tabular-nums">{won(m.totalBalance)}</span>
                        <span className={`truncate text-[13px] ${sub}`}>{m.email}</span>
                        <span className={`text-right text-[13px] ${sub}`}>계좌 {m.accountCount}개</span>
                      </button>
                    </li>
                  )
                })}
              </ul>
            )}
            {more.error && <Alert>{more.error}</Alert>}
            {hasNext && (
              <button type="button" onClick={loadMore} disabled={more.busy} className={`${secondary} my-4 w-full`}>
                {more.busy ? '불러오는 중' : '회원 더 보기'}
              </button>
            )}
          </>
        }
      >
        {selected && (
          <Detail
            key={selected}
            memberId={selected}
            onChanged={(status) => {
              // 검색어를 지워도 방금 바꾼 회원이 그대로 보이게 한다.
              select(selected)
              if (status) setChanged((old) => ({ ...old, [selected]: status }))
            }}
            onMoneyMoved={() => {
              // 보낸 회원과 받은 회원의 잔액이 모두 바뀌므로 목록도 다시 불러온다.
              select(selected)
              reload()
            }}
          />
        )}
      </Split>
    </>
  )
}

/** 사유를 받고 상태를 바꾸는 일 하나. */
interface Change {
  title: string
  effect: string
  submit: string
  done: string
  blocking: boolean
  path: string
  status: MemberStatus | AccountStatus
}

function memberChange({ memberId, name, status }: MemberDetail): Change {
  const path = `/api/v1/admin/members/${memberId}/status`
  return status === 'ACTIVE'
    ? {
        title: `${name} 회원 잠그기`,
        effect: '로그인, 송금, 충전, 계좌 만들기, 한도 변경을 막습니다. 돈을 받는 것은 막지 않습니다.',
        submit: '잠그기',
        done: '회원을 잠갔습니다',
        blocking: true,
        path,
        status: 'LOCKED',
      }
    : {
        title: `${name} 회원 잠금 풀기`,
        effect: '다시 로그인하고 송금할 수 있습니다. 정지된 계좌는 따로 풀어야 합니다.',
        submit: '잠금 풀기',
        done: '회원 잠금을 풀었습니다',
        blocking: false,
        path,
        status: 'ACTIVE',
      }
}

function accountChange(no: string, status: AccountStatus): Change {
  const path = `/api/v1/admin/accounts/${no}/status`
  return status === 'ACTIVE'
    ? {
        title: `계좌 ${accountNo(no)} 정지하기`,
        effect: '이 계좌는 송금, 충전, 입금을 모두 할 수 없습니다. 잔액은 그대로 남습니다.',
        submit: '정지하기',
        done: '계좌를 정지했습니다',
        blocking: true,
        path,
        status: 'FROZEN',
      }
    : {
        title: `계좌 ${accountNo(no)} 정지 풀기`,
        effect: '이 계좌로 다시 송금, 충전, 입금을 할 수 있습니다.',
        submit: '정지 풀기',
        done: '계좌 정지를 풀었습니다',
        blocking: false,
        path,
        status: 'ACTIVE',
      }
}

interface DetailProps {
  memberId: number
  onChanged: (status?: MemberStatus) => void
  onMoneyMoved: () => void
}

function Detail({ memberId, onChanged, onMoneyMoved }: DetailProps) {
  const { data: member, error, reload } = useLoad(() => api<MemberDetail>(`/api/v1/admin/members/${memberId}`), [memberId])
  const [change, setChange] = useState<Change>()
  const trial = !!useTrial()
  const [notice, setNotice] = useState<{ message: string; before: typeof member }>()
  const [version, setVersion] = useState(0)
  // 거래를 펼쳐 놓은 계좌
  const [opened, setOpened] = useState<string>()

  if (!member) return error ? <Alert onRetry={reload}>{error}</Alert> : <Loading />
  const locked = member.status === 'LOCKED'

  const ask = (next: Change) => {
    setNotice(undefined)
    setChange(next)
  }
  const done = (finished: Change) => {
    setChange(undefined)
    setNotice({ message: finished.done, before: member })
    setVersion((v) => v + 1)
    onChanged(finished.path.includes('/members/') ? (finished.status as MemberStatus) : undefined)
    reload()
  }

  return (
    <>
      <div className="border-t-2 border-ink pt-4.5">
        <div className="flex flex-wrap items-start justify-between gap-x-6 gap-y-3">
          <div className="min-w-0">
            <h2 className="text-[28px] leading-snug font-bold wrap-anywhere">
              {member.name}
              {locked && <span className="ml-3 align-middle text-lg text-coral">잠김</span>}
            </h2>
            <p className="wrap-anywhere text-mute">{member.email}</p>
          </div>
          {member.role === 'ADMIN' ? (
            <p className="text-[15px] text-mute">관리자는 잠글 수 없습니다.</p>
          ) : (
            <button type="button" aria-haspopup="dialog" disabled={trial} onClick={() => ask(memberChange(member))} className={secondary}>
              {locked ? '잠금 풀기' : '회원 잠그기'}
            </button>
          )}
        </div>
        <p role="status" className="min-h-6 font-semibold text-sea">
          {notice && notice.before !== member && notice.message}
        </p>
        {error && <Alert onRetry={reload}>{error}</Alert>}
        <div className="mt-2">
          <Rows
            items={[
              ['회원 번호', member.memberId],
              ['가입일', fullDay(member.createdAt)],
              ['계좌 잔액 합계', won(member.accounts.reduce((sum, a) => sum + a.balance, 0))],
            ]}
          />
        </div>
      </div>

      <section>
        <h3 className="mb-1.5 text-[17px] font-semibold">계좌</h3>
        {member.accounts.length === 0 && <p className="border-t border-line py-4 text-mute">만든 계좌가 없습니다.</p>}
        <ul>
          {member.accounts.map((a) => (
            <li key={a.accountNo} className="border-t border-line py-3">
              <div className="flex flex-wrap items-center justify-between gap-x-6 gap-y-2">
                <div>
                  <p className="font-medium tabular-nums">
                    {accountNo(a.accountNo)}
                    {a.status === 'FROZEN' && <strong className="ml-2.5 text-[15px] text-coral">정지</strong>}
                  </p>
                  <p className="text-sm text-mute">1일 송금 한도 {won(a.dailyLimit)}</p>
                </div>
                <div className="flex grow items-center justify-end gap-4">
                  <span className="font-semibold tabular-nums">{won(a.balance)}</span>
                  <button
                    type="button"
                    aria-expanded={opened === a.accountNo}
                    aria-label={`계좌 ${accountNo(a.accountNo)} 거래 보기`}
                    onClick={() => setOpened(opened === a.accountNo ? undefined : a.accountNo)}
                    className={chip}
                  >
                    {opened === a.accountNo ? '거래 접기' : '거래 보기'}
                  </button>
                  <button
                    type="button"
                    aria-haspopup="dialog"
                    aria-label={`계좌 ${accountNo(a.accountNo)} ${a.status === 'FROZEN' ? '정지 풀기' : '정지하기'}`}
                    disabled={trial}
                    onClick={() => ask(accountChange(a.accountNo, a.status))}
                    className={`${chip} min-w-24`}
                  >
                    {a.status === 'FROZEN' ? '정지 풀기' : '정지하기'}
                  </button>
                </div>
              </div>
              {opened === a.accountNo && (
                <div className="mt-3">
                  <AccountEntries
                    accountNo={a.accountNo}
                    owner={member.name}
                    onCanceled={() => {
                      setNotice(undefined)
                      setVersion((v) => v + 1)
                      reload()
                      onMoneyMoved()
                    }}
                  />
                </div>
              )}
            </li>
          ))}
        </ul>
      </section>

      <section>
        <h3 className="mb-1.5 text-[17px] font-semibold">이 회원의 관리 기록</h3>
        <AuditList key={version} memberId={memberId} />
      </section>

      {change && (
        <Modal title={change.title} onClose={() => setChange(undefined)}>
          <ReasonForm
            submit={change.submit}
            blocking={change.blocking}
            onSubmit={async (reason) => {
              await api(change.path, { method: 'PATCH', body: { status: change.status, reason } })
              done(change)
            }}
            onClose={() => setChange(undefined)}
          >
            <p>{change.effect}</p>
          </ReasonForm>
        </Modal>
      )}
    </>
  )
}
