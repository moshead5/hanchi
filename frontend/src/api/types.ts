export interface Me {
  memberId: number
  email: string
  name: string
  role: 'USER' | 'ADMIN'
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

export interface Entry {
  entryId: number
  txNo: string
  txType: 'CHARGE' | 'TRANSFER' | 'REVERSAL'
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
  action: 'MEMBER_LOCK' | 'MEMBER_UNLOCK' | 'ACCOUNT_FREEZE' | 'ACCOUNT_UNFREEZE'
  adminId: number
  adminName: string
  memberId: number
  memberName: string
  accountNo: string | null
  reason: string
  createdAt: string
}

export interface AuditPage {
  logs: AuditLog[]
  nextCursor: number | null
  hasNext: boolean
}
