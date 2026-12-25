export interface Me {
  memberId: number
  email: string
  name: string
  role: 'USER' | 'ADMIN'
  createdAt: string
}

export type AccountStatus = 'ACTIVE' | 'FROZEN'

export interface Account {
  accountNo: string
  balance: number
  dailyLimit: number
  status: AccountStatus
}

export interface AccountDetail extends Account {
  remainingLimit: number
}

export interface Card {
  cardNo: string
  status: 'ACTIVE' | 'FROZEN'
  issuedAt: string
}

export interface Entry {
  entryId: number
  txNo: string
  txType: 'CHARGE' | 'TRANSFER' | 'REVERSAL' | 'PAYMENT' | 'REFUND' | 'PAYOUT'
  side: 'DEBIT' | 'CREDIT'
  amount: number
  /** 수수료를 없애기 전의 거래에만 0보다 큰 값이 있다. */
  fee?: number
  balanceAfter: number
  memo: string | null
  counterpartyName: string | null
  reversed: boolean
  createdAt: string
}

export interface EntryPage {
  entries: Entry[]
  nextCursor: number | null
  hasNext: boolean
}

export interface TransferRequest {
  fromAccountNo: string
  toAccountNo: string
  amount: number
  memo?: string
}

export interface TransferResult {
  txNo: string
  amount: number
  balanceAfter: number
  createdAt: string
}

export type Repeat = 'ONCE' | 'MONTHLY'

export interface ScheduleRequest extends TransferRequest {
  repeat: Repeat
  date: string
  hour: number
}

export interface ScheduleResult {
  scheduleId: number
  nextRunAt: string
}

interface ScheduleBase {
  fromAccountNo: string
  toAccountNo: string
  receiverName: string
  amount: number
  memo: string | null
  repeat: Repeat
}

export interface Schedule extends ScheduleBase {
  scheduleId: number
  firstRunAt: string
  nextRunAt: string
  /** 잔액이나 한도가 모자라 다시 시도하기를 기다리는 중이 아니면 둘 다 null */
  retryAt: string | null
  retryReason: string | null
}

export interface ScheduleRun extends ScheduleBase {
  runId: number
  scheduledAt: string
  finishedAt: string
  /** 보냈으면 txNo, 못 보냈으면 failureReason만 있다. */
  txNo: string | null
  failureReason: string | null
}

export interface ScheduleList {
  schedules: Schedule[]
  runs: ScheduleRun[]
}

export interface Tokens {
  accessToken: string
  refreshToken: string
  expiresIn: number
}

export type MemberStatus = 'ACTIVE' | 'LOCKED'

interface MemberBase {
  memberId: number
  email: string
  name: string
  role: 'USER' | 'ADMIN'
  status: MemberStatus
  createdAt: string
}

export interface MemberSummary extends MemberBase {
  accountCount: number
  totalBalance: number
}

export interface MemberDetail extends MemberBase {
  accounts: Account[]
}

export interface MemberPage {
  members: MemberSummary[]
  nextCursor: number | null
  hasNext: boolean
}

export interface AuditLog {
  logId: number
  action:
    | 'MEMBER_LOCK'
    | 'MEMBER_UNLOCK'
    | 'ACCOUNT_FREEZE'
    | 'ACCOUNT_UNFREEZE'
    | 'SETTLEMENT_RUN'
    | 'DIFF_RESOLVE'
    | 'TRANSFER_REVERSAL'
    | 'TRANSFER_SIMULATION'
    | 'MERCHANT_CREATE'
    | 'MERCHANT_KEY_REISSUE'
  adminId: number
  adminName: string
  /** 정산 기록에는 회원이 없다. */
  memberId: number | null
  memberName: string | null
  accountNo: string | null
  /** 취소한 송금. 송금 취소가 아니면 null */
  txNo: string | null
  reason: string
  createdAt: string
}

export interface AuditPage {
  logs: AuditLog[]
  nextCursor: number | null
  hasNext: boolean
}

export type SettlementStatus = 'RUNNING' | 'COMPLETED' | 'MISMATCH' | 'FAILED'

export interface Settlement {
  businessDate: string
  status: SettlementStatus
  chargeAmount: number
  transferCount: number
  transferAmount: number
  reversalAmount: number
  paymentAmount: number
  refundAmount: number
  payoutAmount: number
  feeAmount: number
  debitTotal: number
  creditTotal: number
  /** 아직 조치하지 않은 불일치 수 */
  diffCount: number
  startedAt: string
  finishedAt: string | null
}

export interface Diff {
  id: number
  checkType: 'V1' | 'V2' | 'V3' | 'V4'
  accountNo: string | null
  txNo: string | null
  expected: number
  actual: number
  resolution: string | null
  resolvedAt: string | null
}

export interface SettlementDetail {
  settlement: Settlement
  accountCount: number
  cashBalance: number
  memberBalance: number
  feeBalance: number
  /** 가맹점에 아직 지급하지 않은 결제 대금 */
  salesBalance: number
  diffs: Diff[]
}

export interface ServerStatus {
  checkedAt: string
  startedAt: string
  databaseUp: boolean
  /** 모니터링이 꺼져 있으면 traffic과 disk가 null이다. */
  traffic: {
    requestsPerMinute: number
    /** 최근 5분에 요청이 없으면 null */
    responseTimeMs: number | null
    errors: number
    rejected: number
  } | null
  disk: { totalBytes: number; usedBytes: number } | null
}

export interface Simulation {
  status: 'READY' | 'RUNNING' | 'COMPLETED' | 'FAILED'
  total: number
  concurrency: number
  succeeded: number
  rejected: number
  startedAt: string | null
  accounts: { accountNo: string; startBalance: number; balance: number }[]
  /** 성공한 송금. from과 to는 accounts의 순번이다. */
  transfers: { from: number; to: number; amount: number }[]
  result: { elapsedMs: number; recorded: number; wrongAccounts: number } | null
}

/** 네 목록의 i번째 값은 from에서 stepSeconds를 i번 더한 시각의 값이다. 모니터링이 꺼져 있으면 비어 있다. */
export interface ServerHistory {
  from: string
  stepSeconds: number
  requestsPerMinute: (number | null)[]
  responseTimeMs: (number | null)[]
  cpuPercent: (number | null)[]
  memoryPercent: (number | null)[]
}

export interface Notification {
  notificationId: number
  type: string
  title: string
  body: string
  accountNo: string | null
  read: boolean
  createdAt: string
}

export interface NotificationPage {
  notifications: Notification[]
  nextCursor: number | null
  hasNext: boolean
}

export interface Unread {
  /** 100이면 100개 이상 */
  count: number
  latestId: number | null
}
