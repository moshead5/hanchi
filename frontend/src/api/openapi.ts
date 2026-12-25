/** 관리자 화면에 필요한 만큼만 적은 OpenAPI 문서 형식 */
interface Schema {
  $ref?: string
  example?: unknown
  properties?: Record<string, Schema>
  [key: string]: unknown
}

interface Operation {
  operationId?: string
  tags?: string[]
  summary?: string
  description?: string
  parameters?: { name: string; in: string; example?: unknown; schema?: Schema }[]
  requestBody?: { content: Record<string, { schema?: Schema }> }
  'x-permission'?: Permission
  [key: string]: unknown
}

export interface OpenApi {
  paths: Record<string, Record<string, Operation>>
  components?: { schemas?: Record<string, Schema> }
  tags?: { name: string }[]
  servers?: { url: string }[]
}

type Permission = 'PUBLIC' | 'MEMBER' | 'ADMIN' | 'MERCHANT'

export interface Endpoint {
  id: string
  /** Swagger UI가 API를 찾을 때 쓰는 이름 */
  operationId: string
  method: string
  path: string
  group: string
  name: string
}

export const KEY = 'Idempotency-Key'
const PERMISSION: Record<Permission, string> = {
  PUBLIC: '누구나',
  MEMBER: '로그인한 회원',
  ADMIN: '관리자만',
  MERCHANT: '비밀 키를 받은 가맹점 서버',
}
const GROUPS = ['인증·회원', '계좌', '충전·송금', '예약 송금·자동이체', '체크카드', '가맹점 결제', '알림', '관리자']
const METHODS = ['get', 'post', 'put', 'patch', 'delete']

const orderOf = (group: string) => {
  const index = GROUPS.indexOf(group)
  return index < 0 ? GROUPS.length : index
}

export function parse(doc: OpenApi): Endpoint[] {
  const endpoints = Object.entries(doc.paths).flatMap(([path, item]) =>
    METHODS.filter((method) => item[method]).map((method): Endpoint => {
      const op = item[method]!
      return {
        id: `${method} ${path}`,
        operationId: op.operationId ?? '',
        method: method.toUpperCase(),
        path,
        group: op.tags?.[0] ?? '기타',
        name: op.summary ?? path,
      }
    }),
  )
  return endpoints.sort(
    (a, b) => orderOf(a.group) - orderOf(b.group) || a.path.localeCompare(b.path) || a.method.localeCompare(b.method),
  )
}

/** 요청에서 테스트 회원의 계좌번호가 들어갈 자리. 받는 계좌는 두 번째 계좌가 있을 때만 채운다. */
export const accountValues = ([first, second]: string[] = []): Record<string, string> => ({
  ...(first && { accountNo: first, fromAccountNo: first }),
  ...(second && { toAccountNo: second }),
})

/**
 * 서버의 문서를 Swagger UI에서 바로 실행할 수 있게 고친다. 원본은 바꾸지 않는다.
 * 순서를 왼쪽 목록과 맞추고, 쓸 수 있는 사람을 설명에 적고, 중복 방지 키와 테스트 회원의 계좌번호를 채운다.
 */
export function forSwagger(original: OpenApi, origin: string, accounts?: string[]): OpenApi {
  const doc = structuredClone(original)
  const mine = accountValues(accounts)

  // 서버가 적은 주소는 프록시 뒤에서 http로 나올 수 있어, 지금 화면의 주소로 바꾼다.
  doc.servers = [{ url: origin }]
  const sorted = parse(doc)
  doc.tags = [...new Set(sorted.map((e) => e.group))].map((name) => ({ name }))
  doc.paths = Object.fromEntries(sorted.map((e) => [e.path, doc.paths[e.path]!]))
  for (const item of Object.values(doc.paths)) {
    for (const method of METHODS) {
      const op = item[method]
      if (!op) continue
      op.description = `${op.description ?? ''}\n\n**쓸 수 있는 사람:** ${PERMISSION[op['x-permission'] ?? 'MEMBER']}`
      for (const p of op.parameters ?? []) {
        // 예시 키를 그대로 두면 모두가 같은 키를 보내 남의 요청과 겹친다.
        const value = p.name === KEY ? crypto.randomUUID() : mine[p.name]
        if (value) p.example = value
      }
      for (const { schema } of Object.values(op.requestBody?.content ?? {})) {
        const body = schema?.$ref ? doc.components?.schemas?.[schema.$ref.split('/').pop()!] : schema
        for (const [name, property] of Object.entries(body?.properties ?? {})) {
          if (mine[name]) property.example = mine[name]
        }
      }
    }
  }
  return doc
}
