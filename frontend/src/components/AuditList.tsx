import { Link } from 'react-router-dom'
import type { AuditLog, AuditPage } from '../api/types'
import { accountNo, day, time } from '../format'
import { usePages } from '../usePages'
import { Alert, Loading, secondary } from './ui'

const ACTION: Record<AuditLog['action'], string> = {
  MEMBER_LOCK: '회원 잠금',
  MEMBER_UNLOCK: '회원 잠금 풀기',
  ACCOUNT_FREEZE: '계좌 정지',
  ACCOUNT_UNFREEZE: '계좌 정지 풀기',
  SETTLEMENT_RUN: '정산 실행',
  DIFF_RESOLVE: '안 맞는 것 처리',
  TRANSFER_REVERSAL: '송금 취소',
  TRANSFER_SIMULATION: '동시 송금 시연',
  MERCHANT_CREATE: '가맹점 등록',
  MERCHANT_KEY_REISSUE: '가맹점 비밀 키 바꾸기',
}
const blocking = (action: AuditLog['action']) => action === 'MEMBER_LOCK' || action === 'ACCOUNT_FREEZE'

/** 관리자가 바꾼 기록. memberId를 주면 그 회원의 기록만 보여준다. */
export default function AuditList({ memberId }: { memberId?: number }) {
  const { pages, error, reload, hasNext, loadMore, more } = usePages<AuditPage>(
    `/api/v1/admin/audit-logs?size=20${memberId ? `&memberId=${memberId}` : ''}`,
  )
  if (!pages) return error ? <Alert onRetry={reload}>{error}</Alert> : <Loading />
  const logs = pages.flatMap((p) => p.logs)
  if (!logs.length) return <p className="border-t border-line py-4 text-mute">아직 기록이 없습니다.</p>
  return (
    <>
      <ul>
        {logs.map((log) => (
          <li key={log.logId} className="grid gap-x-6 gap-y-1 border-t border-line py-3.5 sm:grid-cols-[190px_minmax(0,1fr)]">
            <div>
              <p className={`font-semibold ${blocking(log.action) ? 'text-coral' : 'text-sea'}`}>{ACTION[log.action]}</p>
              <p className="text-sm text-mute">{day(log.createdAt)} {time(log.createdAt)}</p>
            </div>
            <div className="min-w-0">
              <p className="wrap-anywhere">{log.reason}</p>
              <p className="flex flex-wrap gap-x-3 text-sm text-mute">
                {!memberId && log.memberId && (
                  <Link to={`/admin/members?member=${log.memberId}`} className="font-semibold text-sea underline-offset-4 hover:underline">
                    {log.memberName} 회원
                  </Link>
                )}
                {log.accountNo && <span>계좌 {accountNo(log.accountNo)}</span>}
                {log.txNo && <span className="wrap-anywhere">거래번호 {log.txNo}</span>}
                <span>담당: {log.adminName}</span>
              </p>
            </div>
          </li>
        ))}
      </ul>
      {more.error && <Alert>{more.error}</Alert>}
      {hasNext && (
        <button type="button" onClick={loadMore} disabled={more.busy} className={`${secondary} mt-4 w-full`}>
          {more.busy ? '불러오는 중' : '이전 기록 더 보기'}
        </button>
      )}
    </>
  )
}
