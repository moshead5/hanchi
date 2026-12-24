import { useEffect, useRef } from 'react'
import type { Simulation } from '../api/types'
import { won } from '../format'

const REPLAY_MS = 9000
const COIN_MS = 800
/** 서버 확인 사이에 끝난 송금을 이 시간에 걸쳐 나눠 보여준다. 확인 간격보다 조금 길어야 끊겨 보이지 않는다. */
const CATCH_UP_MS = 400
/** 다 그리면 선으로 가득 차므로 화면 한 번에 동전은 두 개까지만 띄운다. */
const COINS_PER_FRAME = 2

interface Coin {
  from: number
  to: number
  at: number
}

interface Props {
  data: Simulation
  /** live는 서버가 보내는 대로 따라가고, replay는 끝난 송금을 처음부터 다시 보여준다. 없으면 멈춘 그림이다. */
  play?: 'live' | 'replay'
  onCount: (count: number) => void
  onEnd: () => void
}

/** 시연용 계좌를 원으로 둘러놓고, 서버가 실제로 보낸 송금을 끝난 순서대로 보여준다. */
export default function TransferCircle({ data, play, onCount, onEnd }: Props) {
  const ref = useRef<HTMLCanvasElement>(null)
  const latest = useRef(data)
  latest.current = data

  useEffect(() => {
    if (play) return
    const canvas = ref.current!
    const still = () => paint(canvas, data.accounts.map((a) => a.balance), sum(data), [], 0)
    still()
    const observer = new ResizeObserver(still)
    observer.observe(canvas)
    return () => observer.disconnect()
  }, [play, data])

  useEffect(() => {
    if (!play) return
    // 화면을 떠나면 ref가 먼저 비워지고 한 번 더 그릴 수 있어, 처음에 잡아 둔다.
    const canvas = ref.current!
    const balances: number[] = []
    let coins: Coin[] = []
    let count = 0
    let reported = 0
    let start = 0
    let last = 0
    let frame = requestAnimationFrame(function draw(now) {
      start ||= now
      const { accounts, transfers, status } = latest.current
      if (!balances.length) balances.push(...accounts.map((a) => a.startBalance))
      const left = transfers.length - count
      const goal =
        play === 'live'
          ? count + Math.ceil(left * Math.min(1, (now - (last || now)) / CATCH_UP_MS))
          : Math.min(transfers.length, Math.round(((now - start) / REPLAY_MS) * transfers.length))
      last = now
      for (let shown = 0; count < goal; count++, shown++) {
        const { from, to, amount } = transfers[count]!
        balances[from]! -= amount
        balances[to]! += amount
        if (shown < COINS_PER_FRAME) coins.push({ from, to, at: now })
      }
      coins = coins.filter((c) => now - c.at < COIN_MS)
      paint(canvas, balances, sum(latest.current), coins, now)
      const ended = status !== 'RUNNING' && count === transfers.length && !coins.length
      // 숫자를 매 프레임 바꾸면 읽을 수 없다.
      if (now - reported > 90 || ended) {
        reported = now
        onCount(count)
      }
      if (ended) onEnd()
      else frame = requestAnimationFrame(draw)
    })
    return () => cancelAnimationFrame(frame)
    // 데이터는 latest로 읽는다. 여기에 넣으면 서버를 확인할 때마다 처음부터 다시 그린다.
  }, [play])

  return (
    <canvas
      ref={ref}
      role="img"
      aria-label="시연용 계좌가 원을 이루고 서로 돈을 보내는 그림"
      className="block h-90 w-full sm:h-110"
    />
  )
}

/** 서버가 DB에서 읽은 잔액의 합계. 화면에서 계산한 잔액을 더하면 언제나 맞을 수밖에 없어 확인이 되지 않는다. */
export const sum = ({ accounts }: Simulation) => accounts.reduce((total, a) => total + a.balance, 0)

function paint(canvas: HTMLCanvasElement, balances: number[], total: number, coins: Coin[], now: number) {
  const { clientWidth: w, clientHeight: h } = canvas
  const ratio = Math.min(2, window.devicePixelRatio || 1)
  if (canvas.width !== Math.round(w * ratio) || canvas.height !== Math.round(h * ratio)) {
    canvas.width = Math.round(w * ratio)
    canvas.height = Math.round(h * ratio)
  }
  const g = canvas.getContext('2d')!
  g.setTransform(ratio, 0, 0, ratio, 0, 0)
  g.clearRect(0, 0, w, h)
  g.lineCap = 'round'
  const cx = w / 2
  const cy = h / 2
  // 아직 만든 계좌가 없어도 자리는 보여준다.
  const bubbles = balances.length ? balances : Array<number>(20).fill(0)
  const at = (i: number) => {
    const angle = (i / bubbles.length - 0.25) * Math.PI * 2
    return [cx + Math.min(cx - 34, 270) * Math.cos(angle), cy + (cy - 34) * Math.sin(angle)] as const
  }
  const dot = (x: number, y: number, r: number, color: string) => {
    g.fillStyle = color
    g.beginPath()
    g.arc(x, y, r, 0, Math.PI * 2)
    g.fill()
  }

  for (const { from, to, at: sentAt } of coins) {
    const [x1, y1] = at(from)
    const [x2, y2] = at(to)
    const mx = (x1 + x2) / 4 + cx / 2
    const my = (y1 + y2) / 4 + cy / 2
    const k = Math.min(1, (now - sentAt) / COIN_MS)
    const u = k * k * (3 - 2 * k)
    g.strokeStyle = `rgba(255,185,143,${0.45 * (1 - k)})`
    g.lineWidth = 2
    g.beginPath()
    g.moveTo(x1, y1)
    g.quadraticCurveTo(mx, my, x2, y2)
    g.stroke()
    const curve = (a: number, m: number, b: number) => (1 - u) ** 2 * a + 2 * u * (1 - u) * m + u * u * b
    dot(curve(x1, mx, x2), curve(y1, my, y2), 5, '#ffb98f')
  }

  // 잔액이 많을수록 큰 방울로 그린다. 처음에는 계좌마다 10만원쯤 있다.
  bubbles.forEach((balance, i) => {
    const [x, y] = at(i)
    const r = 6 + 10 * Math.min(1.4, balance / 100_000)
    dot(x, y, r, '#bfe6f3')
    dot(x - r * 0.32, y - r * 0.34, r * 0.3, '#fff')
  })

  dot(cx, cy, 82, '#052f57')
  g.strokeStyle = '#3b86c0'
  g.lineWidth = 1.5
  g.stroke()
  g.textAlign = 'center'
  const { fontFamily } = getComputedStyle(canvas)
  g.fillStyle = '#c4e6f5'
  g.font = `500 15px ${fontFamily}`
  g.fillText(`계좌 ${bubbles.length}개 합계`, cx, cy - 16)
  g.fillStyle = '#fff'
  g.font = `700 22px ${fontFamily}`
  g.fillText(balances.length ? won(total) : '준비 전', cx, cy + 17)
}
