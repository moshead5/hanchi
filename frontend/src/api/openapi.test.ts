import { describe, expect, it } from 'vitest'
import { buildRequest, type OpenApi, parse } from './openapi'

const doc: OpenApi = {
  paths: {
    '/api/v1/transfers': {
      post: {
        tags: ['충전·송금'],
        summary: '송금',
        'x-permission': 'MEMBER',
        parameters: [{ name: 'Idempotency-Key', in: 'header', required: true, schema: { type: 'string' } }],
        requestBody: { content: { 'application/json': { schema: { $ref: '#/components/schemas/TransferRequest' } } } },
        responses: {
          '409': { content: { 'application/json': { examples: { INSUFFICIENT_BALANCE: { summary: '잔액이 부족합니다.' } } } } },
          '201': { content: { 'application/json': { schema: { $ref: '#/components/schemas/TransferResponse' } } } },
        },
      },
    },
    '/api/v1/accounts/{accountNo}/entries': {
      get: {
        tags: ['계좌'],
        summary: '거래 내역',
        parameters: [
          { name: 'accountNo', in: 'path', required: true, schema: { type: 'string' } },
          { name: 'cursor', in: 'query', schema: { type: 'integer', format: 'int64' } },
          { name: 'size', in: 'query', schema: { type: 'integer', default: 20 } },
        ],
        responses: { '204': {} },
      },
    },
  },
  components: {
    schemas: {
      TransferRequest: {
        type: 'object',
        required: ['amount'],
        properties: {
          amount: { type: 'integer', format: 'int64', example: 50000 },
          memo: { type: 'string', description: '메모' },
        },
      },
      TransferResponse: { type: 'object', properties: { txNo: { type: 'string', example: '01KD' } } },
    },
  },
}
const [entries, transfer] = parse(doc) as [ReturnType<typeof parse>[number], ReturnType<typeof parse>[number]]

describe('parse', () => {
  it('정해진 묶음 순서로 늘어놓는다', () => {
    expect([entries.name, transfer.name]).toEqual(['거래 내역', '송금'])
  })

  it('요청 본문의 필수 여부와 예시를 읽는다', () => {
    expect(transfer.params.map((p) => [p.name, p.in, p.required, p.initial])).toEqual([
      ['Idempotency-Key', 'header', true, ''],
      ['amount', 'body', true, '50000'],
      ['memo', 'body', false, ''],
    ])
  })

  it('성공 응답 예시와 오류 코드를 읽는다', () => {
    expect(transfer.success).toEqual({ status: '201', example: '{\n  "txNo": "01KD"\n}' })
    expect(transfer.errors).toEqual([{ status: '409', code: 'INSUFFICIENT_BALANCE', meaning: '잔액이 부족합니다.' }])
  })
})

describe('buildRequest', () => {
  it('값을 경로, 헤더, 본문에 나눠 담고 빈 값은 뺀다', () => {
    expect(buildRequest(transfer, { 'Idempotency-Key': 'k1', amount: '100', memo: '' })).toEqual({
      path: '/api/v1/transfers',
      options: { method: 'POST', headers: { 'Idempotency-Key': 'k1' }, body: { amount: 100 } },
    })
    expect(buildRequest(entries, { accountNo: '1/2', cursor: '', size: '5' }).path).toBe(
      '/api/v1/accounts/1%2F2/entries?size=5',
    )
  })

  it('숫자가 아닌 금액은 그대로 보낸다', () => {
    expect(buildRequest(transfer, { amount: 'abc' }).options.body).toEqual({ amount: 'abc' })
  })
})

it('목록은 예시를 채우고 JSON 배열로 보낸다', () => {
  const [read] = parse({
    paths: {
      '/read': {
        post: {
          requestBody: {
            content: {
              'application/json': {
                schema: { properties: { ids: { type: 'array', items: { type: 'integer', format: 'int64', example: 3012 } } } },
              },
            },
          },
          responses: { '204': {} },
        },
      },
    },
  })
  expect(read!.params[0]!.initial).toBe('[3012]')
  expect(buildRequest(read!, { ids: '[1, 2]' }).options.body).toEqual({ ids: [1, 2] })
  expect(buildRequest(read!, { ids: '1번' }).options.body).toEqual({ ids: '1번' })
})
