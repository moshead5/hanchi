/** 관리자 화면에 필요한 만큼만 적은 OpenAPI 문서 형식 */
interface Schema {
  $ref?: string
  type?: string
  format?: string
  description?: string
  example?: unknown
  default?: unknown
  properties?: Record<string, Schema>
  required?: string[]
  items?: Schema
}

interface Operation {
  tags?: string[]
  summary?: string
  description?: string
  parameters?: { name: string; in: string; description?: string; required?: boolean; schema?: Schema }[]
  requestBody?: { content: Record<string, { schema?: Schema }> }
  responses: Record<
    string,
    { content?: Record<string, { schema?: Schema; examples?: Record<string, { summary?: string }> }> }
  >
  'x-permission'?: Permission
}

export interface OpenApi {
  paths: Record<string, Record<string, Operation>>
  components?: { schemas?: Record<string, Schema> }
}

export type Permission = 'PUBLIC' | 'MEMBER' | 'ADMIN' | 'MERCHANT'

export interface Param {
  name: string
  in: string
  type: string
  required: boolean
  description: string
  initial: string
}

export interface Endpoint {
  id: string
  method: string
  path: string
  group: string
  name: string
  description: string
  permission: Permission
  params: Param[]
  success: { status: string; example: string }
  errors: { status: string; code: string; meaning: string }[]
}

const GROUPS = ['인증·회원', '계좌', '충전·송금', '예약 송금·자동이체', '체크카드', '가맹점 결제', '알림', '관리자']
const METHODS = ['get', 'post', 'put', 'patch', 'delete']
const JSON_TYPE = 'application/json'

const orderOf = (group: string) => {
  const index = GROUPS.indexOf(group)
  return index < 0 ? GROUPS.length : index
}

const typeName = (schema?: Schema) => (schema?.format === 'int64' ? 'Long' : (schema?.type ?? 'object'))
const text = (value: unknown): string =>
  value === undefined || value === null ? '' : Array.isArray(value) ? JSON.stringify(value) : String(value)
/** 목록은 항목의 예시로 [3012]처럼 채운다. */
const initialOf = (schema?: Schema) =>
  text(schema?.example ?? schema?.default ?? (schema?.items?.example === undefined ? undefined : [schema.items.example]))

export function parse(doc: OpenApi): Endpoint[] {
  const resolve = (schema?: Schema): Schema | undefined =>
    schema?.$ref ? doc.components?.schemas?.[schema.$ref.split('/').pop()!] : schema

  const example = (raw?: Schema, depth = 0): unknown => {
    const schema = resolve(raw)
    if (!schema || depth > 5) return null
    if (schema.example !== undefined) return schema.example
    if (schema.type === 'array') return [example(schema.items, depth + 1)]
    if (schema.properties) {
      return Object.fromEntries(Object.entries(schema.properties).map(([k, v]) => [k, example(v, depth + 1)]))
    }
    return null
  }

  const endpoints = Object.entries(doc.paths).flatMap(([path, item]) =>
    METHODS.filter((method) => item[method]).map((method): Endpoint => {
      const op = item[method]!
      const body = resolve(op.requestBody?.content[JSON_TYPE]?.schema)
      const statuses = Object.keys(op.responses).sort()
      const ok = statuses.find((s) => s.startsWith('2')) ?? ''
      const okSchema = op.responses[ok]?.content?.[JSON_TYPE]?.schema
      return {
        id: `${method} ${path}`,
        method: method.toUpperCase(),
        path,
        group: op.tags?.[0] ?? '기타',
        name: op.summary ?? path,
        description: op.description ?? '',
        permission: op['x-permission'] ?? 'MEMBER',
        params: [
          ...(op.parameters ?? []).map((p) => ({
            name: p.name,
            in: p.in,
            type: typeName(p.schema),
            required: p.required ?? false,
            description: p.description ?? '',
            initial: initialOf(p.schema),
          })),
          ...Object.entries(body?.properties ?? {}).map(([name, schema]) => ({
            name,
            in: 'body',
            type: typeName(schema),
            required: body?.required?.includes(name) ?? false,
            description: schema.description ?? '',
            initial: initialOf(schema),
          })),
        ],
        success: { status: ok, example: okSchema ? JSON.stringify(example(okSchema), null, 2) : '' },
        errors: statuses.flatMap((status) =>
          Object.entries(op.responses[status]?.content?.[JSON_TYPE]?.examples ?? {}).map(([code, e]) => ({
            status,
            code,
            meaning: e.summary ?? '',
          })),
        ),
      }
    }),
  )
  return endpoints.sort(
    (a, b) => orderOf(a.group) - orderOf(b.group) || a.path.localeCompare(b.path) || a.method.localeCompare(b.method),
  )
}

/** 입력값으로 실제 요청을 만든다. 빈 값은 보내지 않아 서버의 필수값 검사를 그대로 볼 수 있다. */
export function buildRequest(endpoint: Endpoint, values: Record<string, string>) {
  let path = endpoint.path
  const query = new URLSearchParams()
  const headers: Record<string, string> = {}
  const body: Record<string, unknown> = {}
  for (const p of endpoint.params) {
    const value = values[p.name] ?? ''
    if (p.in === 'path') path = path.replace(`{${p.name}}`, encodeURIComponent(value.trim() || '-'))
    else if (!value) continue
    else if (p.in === 'query') query.set(p.name, value)
    else if (p.in === 'header') headers[p.name] = value
    else body[p.name] = toJson(p.type, value)
  }
  const hasBody = endpoint.params.some((p) => p.in === 'body')
  return {
    path: query.size ? `${path}?${query}` : path,
    options: { method: endpoint.method, headers, body: hasBody ? body : undefined },
  }
}

/** 숫자나 목록이 아닌 값은 문자열 그대로 보내 서버가 거절하는 모습을 볼 수 있게 한다. */
function toJson(type: string, value: string): unknown {
  if (type === 'Long' || type === 'integer' || type === 'number') {
    return value.trim() && Number.isFinite(Number(value)) ? Number(value) : value
  }
  if (type === 'array') {
    try {
      return JSON.parse(value)
    } catch {
      return value
    }
  }
  return type === 'boolean' && /^(true|false)$/.test(value) ? value === 'true' : value
}
