import type { ComponentProps, ReactNode } from 'react'

const base =
  'inline-flex items-center justify-center rounded-sm font-semibold transition active:scale-[.97] disabled:opacity-45 disabled:active:scale-100'
export const primary = `${base} min-h-12 bg-sea px-6 text-white enabled:hover:brightness-110`
export const secondary = `${base} min-h-12 border border-sea bg-white px-5 text-sea`
export const chip = `${base} min-h-11 border border-edge bg-white px-4 text-[15px] !font-medium text-ink`
export const input =
  'h-13 w-full min-w-0 rounded-sm border border-edge bg-white px-4 text-[17px] text-ink placeholder:text-mute aria-invalid:border-danger'

type FieldProps = ComponentProps<'input'> & { id: string; label: string; hint?: ReactNode; error?: boolean }

export function Field({ id, label, hint, error, className = '', ...props }: FieldProps) {
  return (
    <div className="flex flex-col gap-1.5">
      <label htmlFor={id} className="text-[15px] font-medium">
        {label}
      </label>
      <input
        id={id}
        className={`${input} ${className}`}
        aria-invalid={error || undefined}
        aria-describedby={hint ? `${id}-hint` : undefined}
        {...props}
      />
      {hint && (
        <p id={`${id}-hint`} aria-live="polite" className={`text-[15px] ${error ? 'text-danger' : 'text-mute'}`}>
          {hint}
        </p>
      )}
    </div>
  )
}

export function Alert({ children, onRetry }: { children: ReactNode; onRetry?: () => void }) {
  return (
    <div role="alert" className="flex flex-wrap items-center justify-between gap-3 bg-[#fdece4] px-4 py-3 text-[#8a3408]">
      <p>{children}</p>
      {onRetry && (
        <button type="button" onClick={onRetry} className="min-h-11 font-semibold underline underline-offset-4">
          다시 불러오기
        </button>
      )}
    </div>
  )
}

export function Rows({ items }: { items: [string, ReactNode][] }) {
  return (
    <dl>
      {items.map(([name, value]) => (
        <div key={name} className="flex justify-between gap-4 border-t border-line py-2.5">
          <dt className="whitespace-nowrap text-mute">{name}</dt>
          <dd className="text-right font-medium wrap-anywhere">{value}</dd>
        </div>
      ))}
    </dl>
  )
}

export const Loading = () => (
  <p role="status" className="py-10 text-mute">
    불러오는 중입니다.
  </p>
)
