import { useSyncExternalStore } from 'react'
import { getSession, subscribe } from './api/client'

export const useSession = () => useSyncExternalStore(subscribe, getSession)
