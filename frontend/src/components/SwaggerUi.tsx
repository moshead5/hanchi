import { useEffect, useRef } from 'react'
import SwaggerUIBundle, { type SwaggerSystem } from 'swagger-ui-dist/swagger-ui-es-bundle.js'
import StandalonePreset from 'swagger-ui-dist/swagger-ui-standalone-preset.js'
import 'swagger-ui-dist/swagger-ui.css'
import './swagger-ui.css'
import { accountValues, type Audience, forSwagger, KEY, type OpenApi } from '../api/openapi'
import { secondary } from './ui'

const DOCS = '/v3/api-docs'
const urlOf = (audience: Audience) => `${DOCS}?audience=${audience}`

interface SwaggerUiProps {
  /** 테스트 회원의 계좌번호 */
  accounts?: string[]
  /** 요청에 붙일 토큰. Authorize에 직접 넣은 값이 있으면 부르지 않는다. */
  tokenFor: (path: string) => Promise<string | undefined>
}

/** 한치에는 어두운 화면이 없다. 두면 컴퓨터가 어두운 화면일 때 흰 바탕에 흰 글자가 나온다. */
const lightOnly = { wrapComponents: { DarkModeToggle: () => () => null } }

/** 같은 키로 다시 실행하면 처음 결과가 그대로 오므로, 새로 실행할 때 쓸 키를 만드는 버튼을 키 아래에 둔다. */
const newKeyButton = {
  wrapComponents: {
    parameterRow:
      (Original: unknown, { React }: SwaggerSystem) =>
      (props: { rawParam: { get: (name: string) => unknown }; param: unknown; isExecute: boolean; onChange: Function }) =>
        React.createElement(
          React.Fragment,
          null,
          React.createElement(Original, props),
          props.isExecute && props.rawParam.get('name') === KEY
            ? React.createElement(
                'tr',
                null,
                React.createElement('td'),
                React.createElement(
                  'td',
                  null,
                  React.createElement(
                    'button',
                    { type: 'button', className: secondary, onClick: () => props.onChange(props.rawParam, crypto.randomUUID()) },
                    '새 중복 방지 키 만들기',
                  ),
                ),
              )
            : null,
        ),
  },
}

/**
 * 이미 열어 둔 API의 입력값은 문서를 바꿔도 그대로이므로 계좌번호만 직접 바꾼다. 금액처럼 고쳐 둔 다른 값은 남긴다.
 * JSON이 아니게 고쳐 둔 본문은 건드리지 않는다.
 */
function fillAccounts({ specActions, oas3Actions, oas3Selectors }: SwaggerSystem, spec: OpenApi, accounts?: string[]) {
  const mine = accountValues(accounts)
  for (const [path, item] of Object.entries(spec.paths)) {
    for (const [method, op] of Object.entries(item)) {
      for (const p of op.parameters ?? []) {
        if (mine[p.name]) specActions.changeParam([path, method], p.name, p.in, mine[p.name]!, false)
      }
      const typed = oas3Selectors.requestBodyValue(path, method)
      if (typeof typed !== 'string') continue
      try {
        const body = JSON.parse(typed)
        const changed = Object.keys(body).filter((name) => mine[name])
        if (!changed.length) continue
        for (const name of changed) body[name] = mine[name]
        oas3Actions.setRequestBodyValue({ value: JSON.stringify(body, null, 2), pathMethod: [path, method] })
      } catch {
        // 고치는 중인 본문이다.
      }
    }
  }
}

/** Swagger UI는 크므로 API 문서 화면을 열 때만 내려받도록 이 파일을 lazy로 부른다. */
export default function SwaggerUi({ accounts, tokenFor }: SwaggerUiProps) {
  const box = useRef<HTMLDivElement>(null)
  const system = useRef<SwaggerSystem>(null)
  const loaded = useRef<{ doc: OpenApi; audience: Audience }>(null)
  const latest = useRef({ accounts, tokenFor })
  latest.current = { accounts, tokenFor }

  useEffect(() => {
    system.current = SwaggerUIBundle({
      domNode: box.current!,
      // 서버의 문서는 하나다. 받은 뒤 고른 쪽만 남긴다.
      urls: [
        { name: '회원', url: urlOf('member') },
        { name: '관리자', url: urlOf('admin') },
      ],
      presets: [SwaggerUIBundle.presets.apis, StandalonePreset],
      layout: 'StandaloneLayout',
      docExpansion: 'none',
      validatorUrl: null,
      plugins: [newKeyButton, lightOnly],
      requestInterceptor: async (request) => {
        if (Object.keys(request.headers ?? {}).some((name) => name.toLowerCase() === 'authorization')) return request
        const token = await latest.current.tokenFor(new URL(request.url, location.origin).pathname)
        if (token) request.headers = { ...request.headers, Authorization: `Bearer ${token}` }
        return request
      },
      responseInterceptor: (response) => {
        const url = new URL(response.url, location.origin)
        if (url.pathname !== DOCS || !response.ok) return response
        const audience = url.searchParams.get('audience') === 'admin' ? 'admin' : 'member'
        const doc: OpenApi = JSON.parse(response.text)
        loaded.current = { doc, audience }
        response.text = JSON.stringify(forSwagger(doc, audience, location.origin, latest.current.accounts))
        return response
      },
    })
  }, [])

  useEffect(() => {
    if (!accounts || !system.current || !loaded.current) return
    const { doc, audience } = loaded.current
    const spec = forSwagger(doc, audience, location.origin, accounts)
    system.current.specActions.updateJsonSpec(spec)
    fillAccounts(system.current, spec, accounts)
  }, [accounts])

  return <div ref={box} className="api-docs min-w-0" />
}
