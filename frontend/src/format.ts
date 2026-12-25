import type { Entry } from './api/types'

export const won = (n: number) => n.toLocaleString('ko-KR') + '원'

/** 1만 원 단위로 떨어지면 300만원처럼 짧게 쓴다. */
export const shortWon = (n: number) =>
  n >= 10_000 && n % 10_000 === 0 ? (n / 10_000).toLocaleString('ko-KR') + '만원' : won(n)

export const accountNo = (no: string) => no.replace(/(\d{4})(?=\d)/g, '$1-')

/** 입력값에서 숫자만 남긴다. */
export const digits = (value: string, max: number) => value.replace(/\D/g, '').slice(0, max)

const seoul = (options: Intl.DateTimeFormatOptions) =>
  new Intl.DateTimeFormat('ko-KR', { timeZone: 'Asia/Seoul', ...options })
const dateFormat = seoul({ month: 'long', day: 'numeric' })
const timeFormat = seoul({ hour: '2-digit', minute: '2-digit', hourCycle: 'h23' })
const fullDayFormat = seoul({ year: 'numeric', month: 'long', day: 'numeric' })
export const fullDay = (iso: string) => fullDayFormat.format(new Date(iso))
export const day = (iso: string) => dateFormat.format(new Date(iso))
const weekdayFormat = seoul({ month: 'long', day: 'numeric', weekday: 'short' })
export const weekday = (iso: string) => weekdayFormat.format(new Date(iso))
/** 며칠 전의 한국 날짜. 2026-12-23 꼴이다. */
export const isoDay = (daysAgo: number) =>
  new Date(Date.now() + (9 - daysAgo * 24) * 3_600_000).toISOString().slice(0, 10)
/** 정각은 '오전 9시'처럼 쓴다. */
export const hourName = (hour: number) => `${hour < 12 ? '오전' : '오후'} ${hour % 12 || 12}시`
/** 2026-12-25 꼴의 날짜와 시각을 한국 시각으로 본다. */
export const seoulTime = (date: string, hour: number) => `${date}T${String(hour).padStart(2, '0')}:00:00+09:00`
export const seoulHour = (iso: string) => (new Date(iso).getUTCHours() + 9) % 24
export const time = (iso: string) => timeFormat.format(new Date(iso))

const TX_TYPE = { CHARGE: '충전', REVERSAL: '송금 취소', PAYMENT: '카드 결제', REFUND: '결제 환불', PAYOUT: '결제 대금' }

export function describe(entry: Entry) {
  const incoming = entry.side === 'CREDIT'
  const type = entry.txType === 'TRANSFER' ? (incoming ? '입금' : '송금') : TX_TYPE[entry.txType]
  return {
    incoming,
    type,
    who: entry.counterpartyName ?? (entry.txType === 'CHARGE' ? '가상 머니 충전' : type),
    signed: (incoming ? '+' : '−') + won(entry.amount),
  }
}
