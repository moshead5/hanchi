import { useRef, useState } from 'react'
import { api } from './api/client'
import { useLoad } from './useLoad'

interface Page {
  nextCursor: number | null
  hasNext: boolean
}

/** 커서로 이어지는 목록. 첫 페이지를 다시 불러오면 이어 붙인 페이지는 버린다. */
export function usePages<T extends Page>(path: string) {
  const { data: first, error, reload } = useLoad(() => api<T>(path), [path])
  const [older, setOlder] = useState<{ first?: T; pages: T[] }>({ pages: [] })
  const [more, setMore] = useState({ busy: false, error: '' })
  const current = useRef(first)
  current.current = first

  const pages = first ? [first, ...(older.first === first ? older.pages : [])] : undefined
  const last = pages?.at(-1)

  async function loadMore() {
    setMore({ busy: true, error: '' })
    try {
      const page = await api<T>(`${path}&cursor=${last!.nextCursor}`)
      // 기다리는 동안 조건이 바뀌었으면 옛 목록의 다음 페이지이므로 버린다.
      if (current.current === first) setOlder({ first, pages: [...pages!.slice(1), page] })
      setMore({ busy: false, error: '' })
    } catch (e) {
      setMore({ busy: false, error: (e as Error).message })
    }
  }

  return { pages, error, reload, hasNext: last?.hasNext ?? false, loadMore, more }
}
