import { useSearchParams } from 'react-router-dom'
import { api } from './api/client'
import type { Account } from './api/types'
import { useLoad } from './useLoad'

/** 내 계좌 목록과 지금 고른 계좌. 고른 계좌는 주소에 남겨 새로고침해도 유지한다. */
export function useAccounts() {
  const [params, setParams] = useSearchParams()
  const { data, error, reload } = useLoad(
    () => api<{ accounts: Account[] }>('/api/v1/accounts').then((r) => r.accounts),
    [],
  )
  const selected = data?.find((a) => a.accountNo === params.get('account')) ?? data?.[0]
  return {
    accounts: data,
    error,
    reload,
    selected,
    select: (accountNo: string) => setParams({ account: accountNo }, { replace: true }),
  }
}
