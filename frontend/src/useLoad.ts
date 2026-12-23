import { useCallback, useEffect, useState } from 'react'

/** 화면에 들어올 때 불러오고, reload로 다시 불러온다. 늦게 온 이전 응답은 버린다. */
export function useLoad<T>(load: () => Promise<T>, deps: readonly unknown[]) {
  const [state, setState] = useState<{ data?: T; error?: string }>({})
  const [version, setVersion] = useState(0)
  // load는 매번 새로 만들어지므로 deps가 바뀔 때만 다시 부른다.
  const run = useCallback(load, deps)

  useEffect(() => {
    let current = true
    run().then(
      (data) => current && setState({ data }),
      (error: Error) => current && setState((old) => ({ data: old.data, error: error.message })),
    )
    return () => {
      current = false
    }
  }, [run, version])

  return { ...state, reload: () => setVersion((v) => v + 1) }
}
