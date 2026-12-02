export type Draft = {
  employeeId: number
  taskId: number
  date: string
  start: string
  end: string
  breakMinutes: number
  notes: string
  requestKey: string
  overrideRate: string | null
  overrideReason: string
  scope?: { plantationId: number; blockId?: number }
}
export type QueuedDraft = { requestKey: string; scope: string; draft: Draft; issue?: string }

function openDatabase() {
  return new Promise<IDBDatabase>((resolve, reject) => {
    const request = indexedDB.open('agriledger-attendance', 1)
    request.onupgradeneeded = () => {
      const store = request.result.createObjectStore('drafts', { keyPath: 'requestKey' })
      store.createIndex('scope', 'scope')
    }
    request.onsuccess = () => resolve(request.result)
    request.onerror = () => reject(request.error)
  })
}

async function withDrafts<T>(mode: IDBTransactionMode, action: (store: IDBObjectStore) => IDBRequest<T>) {
  const db = await openDatabase()
  try {
    return await new Promise<T>((resolve, reject) => {
      const transaction = db.transaction('drafts', mode)
      const request = action(transaction.objectStore('drafts'))
      transaction.oncomplete = () => resolve(request.result)
      transaction.onabort = () => reject(transaction.error)
    })
  } finally {
    db.close()
  }
}

export function draftsFor(scope: string) {
  return withDrafts<QueuedDraft[]>('readonly', store => store.index('scope').getAll(scope))
}

export async function putDraft(scope: string, draft: Draft, issue?: string) {
  await withDrafts('readwrite', store => store.put({ scope, requestKey: draft.requestKey, draft, issue } satisfies QueuedDraft))
}

export async function removeDraft(key: string) {
  await withDrafts('readwrite', store => store.delete(key))
}
