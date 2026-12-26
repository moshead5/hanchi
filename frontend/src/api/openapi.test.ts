import { describe, expect, it } from 'vitest'
import { forSwagger, type OpenApi } from './openapi'

const doc: OpenApi = {
  paths: {
    '/api/v1/transfers': {
      post: {
        tags: ['충전·송금'],
        summary: '송금',
        'x-permission': 'MEMBER',
        parameters: [{ name: 'Idempotency-Key', in: 'header', schema: { type: 'string' } }],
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
          { name: 'accountNo', in: 'path', schema: { type: 'string' } },
          { name: 'cursor', in: 'query', schema: { type: 'integer', format: 'int64' } },
          { name: 'size', in: 'query', schema: { type: 'integer', default: 20 } },
        ],
        responses: { '204': {} },
      },
    },
    '/api/v1/admin/members': { get: { tags: ['관리자'], 'x-permission': 'ADMIN', responses: { '200': {} } } },
  },
  components: {
    schemas: {
      TransferRequest: {
        type: 'object',
        required: ['amount'],
        properties: {
          fromAccountNo: { type: 'string', example: '183920475612' },
          toAccountNo: { type: 'string', example: '183920475612' },
          amount: { type: 'integer', format: 'int64', example: 50000 },
          memo: { type: 'string', description: '메모' },
        },
      },
      TransferResponse: { type: 'object', properties: { txNo: { type: 'string', example: '01KD' } } },
    },
  },
}

describe('forSwagger', () => {
  const origin = 'https://hanchi.example'
  const transferOf = (d: OpenApi) => d.paths['/api/v1/transfers']!.post!
  const bodyOf = (d: OpenApi) => d.components!.schemas!.TransferRequest!.properties!

  it('순서, 주소, 쓸 수 있는 사람을 넣고 원본은 바꾸지 않는다', () => {
    const before = structuredClone(doc)
    const made = forSwagger(doc, 'member', origin)
    expect(made.tags).toEqual([{ name: '계좌' }, { name: '충전·송금' }])
    expect(Object.keys(made.paths)).toEqual(['/api/v1/accounts/{accountNo}/entries', '/api/v1/transfers'])
    expect(made.servers).toEqual([{ url: origin }])
    expect(transferOf(made).description).toContain('로그인한 회원')
    expect(doc).toEqual(before)
  })

  it('중복 방지 키는 매번 새로 만든다', () => {
    const key = () => transferOf(forSwagger(doc, 'member', origin)).parameters![0]!.example
    expect(key()).toMatch(/^[0-9a-f-]{36}$/)
    expect(key()).not.toBe(key())
  })

  it('테스트 회원의 계좌번호를 채운다', () => {
    const made = forSwagger(doc, 'member', origin, ['111', '222'])
    expect(bodyOf(made).fromAccountNo!.example).toBe('111')
    expect(bodyOf(made).toAccountNo!.example).toBe('222')
    expect(bodyOf(made).amount!.example).toBe(50000)
    expect(made.paths['/api/v1/accounts/{accountNo}/entries']!.get!.parameters![0]!.example).toBe('111')
  })

  it('계좌가 하나뿐이면 받는 계좌는 문서의 예시로 둔다', () => {
    expect(bodyOf(forSwagger(doc, 'member', origin, ['111'])).toAccountNo!.example).toBe('183920475612')
  })

  it('회원과 관리자 API를 나눈다', () => {
    const admin = forSwagger(doc, 'admin', origin)
    expect(Object.keys(admin.paths)).toEqual(['/api/v1/admin/members'])
    expect(admin.tags).toEqual([{ name: '관리자' }])
  })
})
