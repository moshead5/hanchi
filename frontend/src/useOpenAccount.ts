import { useState } from 'react'
import { api } from './api/client'
import type { Account } from './api/types'

export function useOpenAccount(onOpened: (account: Account) => void) {
  const [state, setState] = useState({ busy: false, error: '' })
  async function open() {
    setState({ busy: true, error: '' })
    try {
      const account = await api<Account>('/api/v1/accounts', { method: 'POST' })
      setState({ busy: false, error: '' })
      onOpened(account)
    } catch (e) {
      setState({ busy: false, error: (e as Error).message })
    }
  }
  return { ...state, open }
}
