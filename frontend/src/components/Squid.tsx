const ARMS = [
  'M96 268C88 292 98 304 88 326',
  'M106 272C100 296 110 306 103 332',
  'M116 274C112 298 119 310 115 336',
  'M125 274C129 298 122 310 127 336',
  'M135 272C141 296 131 306 138 332',
  'M145 268C153 292 143 304 153 326',
]

/** 몸통에 자 눈금이 있는 한치 캐릭터 */
export default function Squid({ className = '' }: { className?: string }) {
  return (
    <svg aria-hidden="true" viewBox="0 0 240 364" className={`float h-auto shrink-0 ${className}`}>
      <g fill="none" stroke="#f28c62" strokeLinecap="round">
        {ARMS.map((d, i) => (
          <path
            key={d}
            d={d}
            className="sway"
            strokeWidth="10"
            style={{ transformOrigin: '120px 262px', animationDelay: `-${i * 0.3}s` }}
          />
        ))}
      </g>
      <g className="sway" style={{ transformOrigin: '150px 262px', animationDuration: '3.4s' }}>
        <path d="M150 262C186 276 180 304 196 318" fill="none" stroke="#f28c62" strokeWidth="8" strokeLinecap="round" />
        <circle cx="204" cy="332" r="25" fill="#fff" />
        <circle cx="204" cy="332" r="19" fill="none" stroke="#0a5a9c" strokeWidth="2.5" />
        <path d="M199 326l6-5v22" fill="none" stroke="#0a5a9c" strokeWidth="4" strokeLinecap="round" strokeLinejoin="round" />
      </g>
      <path
        d="M106 42C76 62 40 94 30 128C50 146 72 152 88 156ZM134 42C164 62 200 94 210 128C190 146 168 152 152 156Z"
        fill="#f28c62"
      />
      <path d="M88 226H152V258Q152 282 120 282Q88 282 88 258Z" fill="#ffc9a8" />
      <path d="M120 16C150 66 168 130 164 208Q162 236 120 240Q78 236 76 208C72 130 90 66 120 16Z" fill="#ffc9a8" />
      <path d="M120 16C150 66 168 130 164 208Q162 236 120 240Q146 226 146 190C148 120 138 60 120 16Z" fill="#fbaa80" />
      {Array.from({ length: 11 }, (_, i) => (
        <path
          key={i}
          d={`M${i % 5 === 0 ? 104 : 120} ${82 + i * 13}H136`}
          stroke="#8e3b1c"
          strokeWidth="3"
          strokeLinecap="round"
        />
      ))}
      {[[102, 104], [138, 136]].map(([eye, pupil]) => (
        <g key={eye}>
          <circle cx={eye} cy="258" r="11" fill="#fff" />
          <circle cx={pupil} cy="259" r="6" fill="#121417" />
        </g>
      ))}
      <path d="M115 270q5 5 10 0" fill="none" stroke="#8e3b1c" strokeWidth="2.5" strokeLinecap="round" />
    </svg>
  )
}
