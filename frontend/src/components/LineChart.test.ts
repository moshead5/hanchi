import { expect, test } from 'vitest'
import { linePath, roundUp } from './LineChart'

test('세로축은 값을 모두 담는 읽기 쉬운 수까지 그린다', () => {
  expect([10, 11, 100, 300, 420, 501].map(roundUp)).toEqual([10, 20, 100, 400, 500, 1000])
})

test('값이 없는 때에서 선을 끊는다', () => {
  expect(linePath([0, 10, null, 5, null, null, 10, 0], 10)).toBe('M0 150.0h0L1 0.0M3 75.0h0M6 0.0h0L7 150.0')
  expect(linePath([null, null], 10)).toBe('')
})
