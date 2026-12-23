/** 이름 "한치"에서 가져온 자 눈금. 금액 막대 아래에 놓는다. */
export default function Ruler({ height, className }: { height: number; className: string }) {
  const ticks = Array.from({ length: 51 }, (_, i) => `M${i * 20} 0V${i % 5 === 0 ? height : height / 2}`).join('')
  return (
    <svg
      aria-hidden="true"
      viewBox={`0 0 1000 ${height}`}
      preserveAspectRatio="none"
      height={height}
      className={`block w-full overflow-visible ${className}`}
    >
      <path d={ticks} fill="none" stroke="currentColor" strokeWidth="1.5" vectorEffect="non-scaling-stroke" />
    </svg>
  )
}
