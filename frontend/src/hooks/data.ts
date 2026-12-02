import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api, query, type Farm, type Worker, type Task } from '../services/api'
import { useWorkspace } from '../contexts/workspace'

export function useData<T>(path: string, enabled = true) {
  return useQuery({ queryKey: ['api', path], queryFn: () => api<T>(path), enabled })
}

export function useFarm() { return useData<Farm>('/settings') }
export function useWorkers(onlyActive = false) {
  return useData<Worker[]>(query('/employees', { size: 100, active: onlyActive || undefined }))
}
export function useTasks() { return useData<Task[]>('/tasks') }

export function useSave<T, V>(action: (value: V) => Promise<T>, after?: (result: T) => void) {
  const cache = useQueryClient()
  const { notify } = useWorkspace()
  return useMutation({
    mutationFn: action,
    networkMode: 'always',
    onSuccess: (result) => {
      void cache.invalidateQueries({ queryKey: ['api'] })
      notify('Saved')
      after?.(result)
    },
  })
}
