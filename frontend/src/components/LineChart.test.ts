import { expect, test } from 'vitest'
import { gaps, linePath, roundUp } from './LineChart'

test('세로축은 값을 모두 담는 읽기 쉬운 수까지 그린다', () => {
  expect([10, 11, 100, 300, 420, 501].map(roundUp)).toEqual([10, 20, 100, 400, 500, 1000])
})

test('값이 없는 때에서 선을 끊는다', () => {
  expect(linePath([0, 10, null, 5, null, null, 10, 0], 10)).toBe('M0 150.0h0L1 0.0M3 75.0h0M6 0.0h0L7 150.0')
  expect(linePath([null, null], 10)).toBe('')
})

test('값이 없는 구간을 선이 끝난 점부터 다시 시작하는 점까지로 묶고, 이유가 바뀌면 나눈다', () => {
  const why = (i: number) => (i < 5 ? '요청 없음' : '기록 없음')
  expect(gaps([null, 1, 1, null, null, null, 1, null], why)).toEqual([
    { from: 0, to: 1, reason: '요청 없음' },
    { from: 2, to: 4.5, reason: '요청 없음' },
    { from: 4.5, to: 6, reason: '기록 없음' },
    { from: 6, to: 7, reason: '기록 없음' },
  ])
  expect(gaps([1, 2], why)).toEqual([])
})
