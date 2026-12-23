import type { ReactNode } from 'react'

export const seaGradient = 'bg-linear-to-b from-sea-light via-sea to-deep text-white'

function Rays() {
  const mask = 'linear-gradient(#000, transparent 82%)'
  return (
    <svg
      viewBox="0 0 1000 400"
      preserveAspectRatio="none"
      className="glow absolute inset-0 size-full opacity-10"
      style={{ maskImage: mask, WebkitMaskImage: mask }}
    >
      <path
        d="M120 0H190L90 400H-60ZM330 0H440L400 330H230ZM620 0H670L700 400H570ZM800 0H920L1090 400H900Z"
        fill="#fff"
      />
    </svg>
  )
}

function Fish({ top, width, seconds, delay, color = '#3587ba' }: Record<'width' | 'seconds' | 'delay', number> & { top: string; color?: string }) {
  return (
    <div
      className="swim absolute left-0 hidden w-full sm:block"
      style={{ top, transform: 'translateX(58%)', animationDuration: `${seconds}s`, animationDelay: `-${delay}s` }}
    >
      <svg viewBox="0 0 120 70" width={width} className="block h-auto">
        {[[0, 22], [52, 4], [62, 42]].map(([x, y]) => (
          <g key={x} transform={`translate(${x} ${y})`}>
            <path d="M4 12C12 1 28 1 38 12C28 23 12 23 4 12ZM36 12L48 3V21Z" fill={color} />
            <circle cx="13" cy="10" r="1.8" fill="#063e72" />
          </g>
        ))}
      </svg>
    </div>
  )
}

const wave = (y: number, height: number) => `M0 ${y}${`q75 ${-height} 150 0t150 0`.repeat(8)}V120H0Z`

function Waves({ height }: { height: number }) {
  const layer = 'drift absolute bottom-0 left-0 w-[200%]'
  return (
    <div className="absolute inset-x-0 bottom-0 overflow-hidden" style={{ height }}>
      <svg viewBox="0 0 2400 120" preserveAspectRatio="none" className={`${layer} h-full`}>
        <path d={wave(40, 26)} fill="#07477f" />
      </svg>
      <svg
        viewBox="0 0 2400 120"
        preserveAspectRatio="none"
        className={`${layer} h-[62%]`}
        style={{ animationDuration: '10s', animationDirection: 'reverse' }}
      >
        <path d={wave(46, 34)} fill="#05365f" />
      </svg>
    </div>
  )
}

const BUBBLES = [
  [52, 30, 12, 1],
  [57, 10, 8, 3.2],
  [61, 40, 16, 4.6],
] as const

function Bubbles() {
  return BUBBLES.map(([left, bottom, size, delay]) => (
    <span
      key={left}
      className="bubble absolute rounded-full border-2 border-[#8cc3e0] opacity-50"
      style={{ left: `${left}%`, bottom, width: size, height: size, animationDelay: `-${delay}s` }}
    />
  ))
}

const WEEDS = [
  [30, 96, '#1e8c86', 0],
  [50, 130, '#2ba79b', 1.3],
  [70, 80, '#1e8c86', 2.4],
] as const

function Seabed() {
  return (
    <>
      <svg viewBox="0 0 220 160" className="absolute right-3 bottom-3.5 h-auto w-[clamp(96px,16vw,210px)]">
        {WEEDS.map(([x, h, color, delay]) => (
          <path
            key={x}
            className="sway"
            style={{ transformOrigin: `${x}px 150px`, animationDuration: '4.2s', animationDelay: `-${delay}s` }}
            d={`M${x} 152c-14 ${-h / 3} 14 ${(-2 * h) / 3} 0 ${-h}`}
            fill="none"
            stroke={color}
            strokeWidth="9"
            strokeLinecap="round"
          />
        ))}
        <path
          d="M140 152V104M140 128L116 106V88M140 118L166 98V76M140 104V72M166 98L184 86"
          fill="none"
          stroke="#ff8e72"
          strokeWidth="10"
          strokeLinecap="round"
          strokeLinejoin="round"
        />
      </svg>
      <svg viewBox="0 0 1000 60" preserveAspectRatio="none" className="absolute bottom-0 left-0 h-11 w-full">
        <path d="M0 26C160 2 300 40 480 24S820 6 1000 30V60H0Z" fill="#e8d2a6" />
        <path d="M0 44C220 26 380 56 600 42S880 34 1000 46V60H0Z" fill="#d9be8a" />
      </svg>
    </>
  )
}

/** 바다 배경. 장식은 모두 화면 낭독기에서 숨긴다. */
export default function Sea({ children, waves, seabed, className = '' }: { children: ReactNode; waves: number; seabed?: boolean; className?: string }) {
  return (
    <section className={`relative overflow-hidden ${seaGradient} ${className}`}>
      <div aria-hidden="true" className="absolute inset-0">
        <Rays />
        <Fish top="13%" width={seabed ? 104 : 74} seconds={34} delay={12} color={seabed ? '#5fb0dc' : undefined} />
        <Waves height={waves} />
        {seabed && <Seabed />}
        <Bubbles />
      </div>
      {children}
    </section>
  )
}
