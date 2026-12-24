import { useSyncExternalStore } from 'react'
import { getSession, subscribe } from './api/client'

export const useSession = () => useSyncExternalStore(subscribe, getSession)

/** 체험 중이면 바꾸는 버튼을 누르지 못하게 한다. 실제로 막는 것은 서버다. */
export const useTrial = () => useSession()?.trial
