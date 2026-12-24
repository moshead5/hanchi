import { type KeyboardEvent, type PointerEvent, type ReactNode, useState } from 'react'
import { day, time } from '../format'

const HEIGHT = 150
const DAY_SECONDS = 86_400

/** 눈금이 읽기 쉬운 수가 되도록 1, 2, 4, 5, 10의 배수로 올린다. */
export function roundUp(max: number) {
  const unit = 10 ** Math.floor(Math.log10(max))
  return unit * [1, 2, 4, 5, 10].find((n) => n * unit >= max * 0.999)!
}

/** 값이 없는 때에서 끊기는 선. 앞뒤가 모두 비어 있는 값은 점으로 보인다. */
export function linePath(values: (number | null)[], top: number) {
  return values
    .map((v, i) => {
      if (v === null) return ''
      const y = (HEIGHT * (1 - v / top)).toFixed(1)
      return (values[i - 1] ?? null) === null ? `M${i} ${y}h0` : `L${i} ${y}`
    })
    .join('')
}

/** 이보다 좁은 구간에는 이유를 적지 않는다. 휴대폰에서도 글자가 구간 안에 들어가는 폭이다. */
const LABEL_SHARE = 0.22

/** 값이 없는 구간. 선이 끝난 점부터 다시 시작하는 점까지이고, 중간에 이유가 바뀌면 나눈다. */
export function gaps(values: (number | null)[], why: (index: number) => string) {
  const last = values.length - 1
  const found: { from: number; to: number; reason: string }[] = []
  values.forEach((v, i) => {
    if (v !== null) return
    const reason = why(i)
    const to = Math.min(last, values[i + 1] === null ? i + 0.5 : i + 1)
    const before = found.at(-1)
    if (values[i - 1] === null && before?.reason === reason) before.to = to
    else found.push({ from: Math.max(0, values[i - 1] === null ? i - 0.5 : i - 1), to, reason })
  })
  return found
}

interface LineChartProps {
  title: string
  from: string
  stepSeconds: number
  values: (number | null)[]
  format: (value: number) => string
  /** 값이 작아도 세로축은 여기까지 그린다. 작은 변화가 커 보이지 않게 한다. */
  min: number
  goal?: number
  /** 값이 없는 이유 */
  why?: (index: number) => string
  children: ReactNode
}

/** 시간에 따라 바뀌는 값 하나를 선으로 보여준다. 가리키거나 화살표 키로 옮기면 그때의 값이 위에 나온다. */
export default function LineChart({ title, from, stepSeconds, values, format, min, goal, why = () => '기록 없음', children }: LineChartProps) {
  const [picked, setPicked] = useState<number>()
  const last = values.length - 1
  const index = picked ?? last
  const value = values[index] ?? null
  const top = roundUp(Math.max(min, ...values.map((v) => v ?? 0)))
  const at = (i: number) => new Date(Date.parse(from) + i * stepSeconds * 1000).toISOString()
  const long = last * stepSeconds >= DAY_SECONDS
  const moment = `${long ? `${day(at(index))} ` : ''}${time(at(index))}`
  const reading = value === null ? why(index) : format(value)
  const left = `${(index / last) * 100}%`
  const y = (v: number) => HEIGHT * (1 - v / top)

  function point(event: PointerEvent<HTMLElement>) {
    const box = event.currentTarget.getBoundingClientRect()
    setPicked(Math.min(last, Math.max(0, Math.round(((event.clientX - box.left) / box.width) * last))))
  }

  function move(event: KeyboardEvent) {
    const next = { ArrowLeft: index - 1, ArrowRight: index + 1, Home: 0, End: last }[event.key]
    if (next === undefined) return
    event.preventDefault()
    setPicked(Math.min(last, Math.max(0, next)))
  }

  return (
    <figure className="min-w-0">
      <figcaption>
        <div className="flex items-baseline justify-between gap-4">
          <h3 className="text-[17px] font-semibold">{title}</h3>
          <p className="text-right text-[15px] text-mute tabular-nums">
            {moment} <strong className="font-semibold text-ink">{reading}</strong>
          </p>
        </div>
        <p className="mb-4 text-sm text-mute">{children}</p>
      </figcaption>
      <div className="grid grid-cols-[3.25rem_minmax(0,1fr)] gap-x-2 text-[13px] text-mute tabular-nums">
        <div aria-hidden="true" className="relative text-right" style={{ height: HEIGHT }}>
          {[top, top / 2, 0].map((v) => (
            <span key={v} className="absolute right-0 -translate-y-1/2" style={{ top: y(v) }}>
              {v ? format(v).replace(/\.0(?=\D)/, '') : 0}
            </span>
          ))}
        </div>
        <div
          role="slider"
          tabIndex={0}
          aria-label={`${title} 그래프의 시각`}
          aria-valuemin={0}
          aria-valuemax={last}
          aria-valuenow={index}
          aria-valuetext={`${moment} ${reading}`}
          onPointerDown={point}
          onPointerMove={point}
          onPointerLeave={() => setPicked(undefined)}
          onKeyDown={move}
          onBlur={() => setPicked(undefined)}
          className="relative cursor-crosshair touch-pan-y"
          style={{ height: HEIGHT }}
        >
          {gaps(values, why).map(({ from, to, reason }) => (
            <span
              key={from}
              aria-hidden="true"
              className="absolute inset-y-0 flex items-end justify-center overflow-hidden bg-[#eef0f2] pb-1.5 whitespace-nowrap"
              style={{ left: `${(from / last) * 100}%`, width: `${((to - from) / last) * 100}%` }}
            >
              {to - from >= last * LABEL_SHARE && reason}
            </span>
          ))}
          <svg aria-hidden="true" viewBox={`0 0 ${last} ${HEIGHT}`} preserveAspectRatio="none" className="absolute inset-0 size-full overflow-visible">
            <g fill="none" className="[&>*]:[vector-effect:non-scaling-stroke]">
              <path d={`M0 0H${last}M0 ${HEIGHT / 2}H${last}`} className="stroke-line" />
              <path d={`M0 ${HEIGHT}H${last}`} className="stroke-edge" />
              {goal && <path d={`M0 ${y(goal)}H${last}`} strokeDasharray="5 4" className="stroke-coral" />}
              <path d={linePath(values, top)} strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" className="stroke-sea" />
            </g>
          </svg>
          {goal && (
            <span className="absolute right-0 bg-white/85 px-1 text-ink" style={{ top: y(goal) + 3 }}>
              목표 {format(goal).replace(/0(?=초)/, '')}
            </span>
          )}
          {picked !== undefined && <span className="absolute inset-y-0 w-px bg-edge" style={{ left }} />}
          {value !== null && (
            <span
              className="absolute size-2.5 -translate-1/2 rounded-full border-2 border-white bg-sea"
              style={{ left, top: y(value) }}
            />
          )}
        </div>
        <div aria-hidden="true" className="col-start-2 flex justify-between pt-2">
          {[0, 0.25, 0.5, 0.75, 1].map((part) => {
            const iso = at(Math.round(last * part))
            return <span key={part}>{last * stepSeconds > DAY_SECONDS ? day(iso) : time(iso)}</span>
          })}
        </div>
      </div>
    </figure>
  )
}
