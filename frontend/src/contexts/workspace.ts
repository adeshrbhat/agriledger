import { createContext, useContext } from 'react'
import type { Login } from '../services/api'

export const Workspace = createContext<{ login: Login; notify: (message: string) => void } | null>(null)
export function useWorkspace() {
  const value = useContext(Workspace)
  if (!value) throw new Error('Workspace context is unavailable.')
  return { ...value, owner: value.login.role === 'OWNER' }
}
