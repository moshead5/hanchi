import { digits } from '../format'
import { chip, primary, secondary } from './ui'

const money = (n: number) => (n ? n.toLocaleString('ko-KR') : '')

interface AmountInputProps {
  id: string
  label: string
  hint: string
  error: boolean
  amount: number
  onChange: (amount: number) => void
  picks: [string, () => void][]
}

export default function AmountInput({ id, label, hint, error, amount, onChange, picks }: AmountInputProps) {
  return (
    <div className="flex flex-col gap-3">
      <label htmlFor={id} className="font-semibold">
        {label}
      </label>
      <div className="flex flex-wrap gap-2.5">
        <div className="flex max-w-85 min-w-0 flex-[1_1_220px] items-center gap-2">
          <input
            id={id}
            autoFocus
            inputMode="numeric"
            autoComplete="off"
            placeholder="0"
            value={money(amount)}
            onChange={(e) => onChange(Number(digits(e.target.value, 9)))}
            aria-invalid={error || undefined}
            aria-describedby={`${id}-hint`}
            className="h-12 w-0 min-w-0 flex-1 rounded-sm border border-edge px-3.5 text-xl font-semibold aria-invalid:border-danger"
          />
          <span className="font-semibold">원</span>
        </div>
        <div className="flex flex-wrap gap-2.5">
          {picks.map(([name, pick]) => (
            <button key={name} type="button" onClick={pick} className={`${chip} min-h-12`}>
              {name}
            </button>
          ))}
        </div>
      </div>
      <p id={`${id}-hint`} aria-live="polite" className={`text-[15px] ${error ? 'text-danger' : 'text-mute'}`}>
        {hint}
      </p>
    </div>
  )
}

export function FormButtons({ submit, disabled, onCancel }: { submit: string; disabled: boolean; onCancel: () => void }) {
  return (
    <div className="flex flex-wrap gap-2.5">
      <button type="submit" disabled={disabled} className={primary}>
        {submit}
      </button>
      <button type="button" onClick={onCancel} className={secondary}>
        취소
      </button>
    </div>
  )
}
