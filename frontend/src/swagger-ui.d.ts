declare module 'swagger-ui-dist/swagger-ui-es-bundle.js' {
  import type { ComponentType, ReactNode } from 'react'

  /** 쓰는 것만 적은 Swagger UI의 형식 */
  export interface SwaggerSystem {
    React: { createElement: (type: unknown, props?: object | null, ...children: ReactNode[]) => ReactNode; Fragment: unknown }
    layoutActions: { show: (thing: string[], shown: boolean) => void }
    specActions: {
      updateJsonSpec: (spec: object) => void
      changeParam: (pathMethod: string[], name: string, location: string, value: string, isXml: boolean) => void
    }
    oas3Selectors: { requestBodyValue: (path: string, method: string) => unknown }
    oas3Actions: { setRequestBodyValue: (change: { value: string; pathMethod: string[] }) => void }
  }

  interface SwaggerRequest {
    url: string
    headers: Record<string, string>
  }

  export default function SwaggerUIBundle(options: {
    domNode: HTMLElement
    spec: object
    requestInterceptor: (request: SwaggerRequest) => SwaggerRequest | Promise<SwaggerRequest>
    plugins: { wrapComponents: Record<string, (original: ComponentType<any>, system: SwaggerSystem) => ComponentType<any>> }[]
    [option: string]: unknown
  }): SwaggerSystem
}
