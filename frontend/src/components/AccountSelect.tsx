import type { Account } from '../api/types'
import { accountNo, won } from '../format'
import { input } from './ui'

interface Props {
  id: string
  label: string
  accounts: Account[]
  value: string
  onChange: (accountNo: string) => void
}

export default function AccountSelect({ id, label, accounts, value, onChange }: Props) {
  return (
    <div className="flex min-w-0 flex-col gap-1.5">
      <label htmlFor={id} className="text-[15px] font-medium">
        {label}
      </label>
      <select id={id} value={value} onChange={(e) => onChange(e.target.value)} className={input}>
        {accounts.map((a) => (
          <option key={a.accountNo} value={a.accountNo}>
            {accountNo(a.accountNo)} ({won(a.balance)}){a.status === 'FROZEN' ? ' 동결' : ''}
          </option>
        ))}
      </select>
    </div>
  )
}
