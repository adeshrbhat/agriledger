export type Login = { accessToken: string; role: 'OWNER' | 'SUPERVISOR'; username: string; expiresAt: string; userId: number; farmId: number }
export type Row = Record<string, string | number | boolean | null | undefined>
export type Worker = Row & { id: number; name: string; active: boolean; code: string; joining_date: string }
export type Task = Row & { id: number; name: string; active: boolean; kannada_name: string }
export type Balance = { balance: number; earned: number; paid: number; other: number; available: number; advance_paid: number }
export type Farm = { name: string; location: string; timezone: string; currency: string; today: string }

let accessToken = ''
let expired: (() => void) | undefined
export class RequestError extends Error {
  constructor(public readonly status: number, message: string) { super(message) }
}
export function session(token: string, onExpiry?: () => void) {
  accessToken = token
  expired = onExpiry
}

export function query(path: string, values: Record<string, string | number | boolean | undefined>) {
  const params = new URLSearchParams()
  for (const [key, value] of Object.entries(values)) {
    if (value !== undefined && value !== '') params.set(key, String(value))
  }
  return params.size ? path + '?' + params.toString() : path
}

async function send(path: string, method: string, data?: unknown, key?: string, token = accessToken) {
  const headers = new Headers()
  const multipart = data instanceof FormData
  if (token) headers.set('Authorization', 'Bearer ' + token)
  if (data !== undefined && !multipart) headers.set('Content-Type', 'application/json')
  if (key) headers.set('Idempotency-Key', key)
  const response = await fetch('/api/v1' + path, { method, headers, body: multipart ? data : data === undefined ? undefined : JSON.stringify(data) })
  if (!response.ok) {
    if (response.status === 401 && path !== '/auth/login' && accessToken === token) expired?.()
    const problem = await response.json().catch(() => ({}))
    throw new RequestError(response.status, problem.detail ?? (response.status === 401 ? 'Invalid username or password.' : 'Request failed.'))
  }
  return response
}

export async function api<T>(path: string, method = 'GET', data?: unknown, key?: string, token?: string): Promise<T> {
  const response = await send(path, method, data, key, token)
  return response.status === 204 ? undefined as T : response.json()
}

export async function exportBlob(path: string) {
  const response = await send(path, 'GET')
  return response.blob()
}

export async function download(path: string, name: string) {
  const url = URL.createObjectURL(await exportBlob(path))
  const link = document.createElement('a')
  link.href = url
  link.download = name
  link.click()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}
