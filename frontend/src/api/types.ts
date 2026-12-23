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
  fee: number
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
  fee: number
  balanceAfter: number
  createdAt: string
}

export interface Tokens {
  accessToken: string
  refreshToken: string
  expiresIn: number
}
