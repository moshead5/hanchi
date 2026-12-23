import { useState } from 'react'
import type { Entry } from '../api/types'
import { day, time, won } from '../format'

const WIDTH = 900
const HEIGHT = 150

/** 최근 거래 뒤의 잔액을 계단 모양으로 보여준다. entries는 최신순이다. */
export default function BalanceChart({ entries }: { entries: Entry[] }) {
  const points = entries.slice(0, 9).reverse()
  const [picked, setPicked] = useState<number>()
  const selected = points.find((p) => p.entryId === picked) ?? points.at(-1)
  if (!selected) return null

  const top = Math.max(...points.map((p) => p.balanceAfter), 1) * 1.1
  const step = WIDTH / points.length
  const x = (i: number) => (i + 0.5) * step
  const y = (balance: number) => HEIGHT - 8 - (balance / top) * (HEIGHT - 16)
  const line =
    points.map((p, i) => (i ? `H${x(i)}V${y(p.balanceAfter)}` : `M${x(0)} ${y(p.balanceAfter)}`)).join('') + `H${WIDTH}`

  return (
    <section className="border-t-2 border-ink pt-4.5">
      <div className="mb-3 flex flex-wrap items-baseline justify-between gap-x-4 gap-y-1">
        <h2 className="text-xl font-semibold">잔액 흐름</h2>
        <p aria-live="polite" className="text-[15px] text-mute">
          {day(selected.createdAt)} {time(selected.createdAt)}, {won(selected.balanceAfter)}
        </p>
      </div>
      <div className="relative" style={{ height: HEIGHT }}>
        <svg aria-hidden="true" viewBox={`0 0 ${WIDTH} ${HEIGHT}`} preserveAspectRatio="none" className="size-full border-b border-line">
          <path d={`${line}V${HEIGHT}H${x(0)}Z`} className="fill-mist" />
          <path d={line} fill="none" className="stroke-sea" strokeWidth="2" vectorEffect="non-scaling-stroke" />
        </svg>
        {points.map((p, i) => (
          <button
            key={p.entryId}
            type="button"
            aria-pressed={p === selected}
            aria-label={`${day(p.createdAt)} ${time(p.createdAt)} 잔액 ${won(p.balanceAfter)}`}
            onClick={() => setPicked(p.entryId)}
            onMouseEnter={() => setPicked(p.entryId)}
            className="group absolute inset-y-0 -translate-x-1/2"
            style={{ left: `${(x(i) / WIDTH) * 100}%`, width: `${100 / points.length}%` }}
          >
            <span
              className="absolute left-1/2 size-3 -translate-1/2 rounded-full border-2 border-white bg-sea transition group-aria-pressed:scale-140 group-aria-pressed:bg-coral"
              style={{ top: y(p.balanceAfter) }}
            />
          </button>
        ))}
      </div>
      <ol aria-hidden="true" className="flex pt-2 text-center text-[13px] text-mute">
        {points.map((p, i) => (
          <li key={p.entryId} className="flex-1">
            {/* 같은 날이 이어지면 첫 점에만 날짜를 쓴다. */}
            {(!i || day(p.createdAt) !== day(points[i - 1]!.createdAt)) && day(p.createdAt).replace(/^\d+월 /, '')}
          </li>
        ))}
      </ol>
    </section>
  )
}
