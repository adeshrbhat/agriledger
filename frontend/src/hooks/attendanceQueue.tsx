import { useQuery, useQueryClient } from '@tanstack/react-query'
import { createContext, useCallback, useContext, useEffect, useRef, useState, type ReactNode } from 'react'
import { useWorkspace } from '../contexts/workspace'
import { api, RequestError } from '../services/api'
import { draftsFor, putDraft, removeDraft, type Draft } from '../services/attendanceDrafts'
import { useOnline } from './online'

function useQueueState() {
  const { login } = useWorkspace()
  const scope = login.farmId + ':' + login.userId
  const online = useOnline()
  const cache = useQueryClient()
  const key = ['attendance-drafts', scope]
  const data = useQuery({ queryKey: key, queryFn: () => draftsFor(scope), networkMode: 'always' })
  const [error, setError] = useState<unknown>()
  const [syncing, setSyncing] = useState(false)
  const busy = useRef(false)
  const sync = useCallback(async (retry = false) => {
    if (!navigator.onLine || busy.current) return
    busy.current = true
    setSyncing(true)
    setError(null)
    try {
      const pending = await draftsFor(scope)
      pending.sort((a,b) => a.draft.date.localeCompare(b.draft.date) || a.draft.start.localeCompare(b.draft.start))
      for (const item of pending) {
        if (item.issue && !retry) continue
        try {
          await api('/work-sessions', 'POST', item.draft, undefined, login.accessToken)
        } catch (failure) {
          if (!(failure instanceof RequestError) || ![400, 403, 404, 409].includes(failure.status)) throw failure
          await putDraft(scope, item.draft, failure.message)
          continue
        }
        await removeDraft(item.requestKey)
        void cache.invalidateQueries({ queryKey: ['api'] })
      }
    } catch (failure) {
      setError(failure)
    } finally {
      await cache.invalidateQueries({ queryKey: ['attendance-drafts', scope] })
      busy.current = false
      setSyncing(false)
    }
  }, [cache, scope, login.accessToken])
  useEffect(() => {
    if (online) void sync()
  }, [online, sync])

  async function queue(items: Draft[]) {
    setError(null)
    try {
      for (const draft of items) await putDraft(scope, draft)
      await cache.invalidateQueries({ queryKey: key })
      if (navigator.onLine) void sync()
      return true
    } catch (failure) {
      setError(failure)
      return false
    }
  }

  async function discard(id: string) {
    try {
      await removeDraft(id)
      await cache.invalidateQueries({ queryKey: key })
    } catch (failure) {
      setError(failure)
    }
  }

  return { items: data.data ?? [], online, syncing, error: error ?? data.error, queue, sync, discard }
}

const AttendanceQueue = createContext<ReturnType<typeof useQueueState> | null>(null)
export function AttendanceQueueProvider({ children }: { children: ReactNode }) {
  const queue = useQueueState()
  return <AttendanceQueue.Provider value={queue}>{children}</AttendanceQueue.Provider>
}

export function useAttendanceQueue() {
  const queue = useContext(AttendanceQueue)
  if (!queue) throw new Error('Attendance queue context is unavailable.')
  return queue
}
