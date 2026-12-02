import { ChevronLeft, ChevronRight, CircleAlert, Layers, X } from 'lucide-react'
import { useEffect, useRef, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import type { Row, Task, Worker } from '../services/api'

export function Heading({ title, subtitle, actions }: { title: string; subtitle?: string; actions?: ReactNode }) {
  const { t } = useTranslation()
  return <header className="page-heading"><div><h1>{t(title)}</h1>{subtitle && <p>{t(subtitle)}</p>}</div>
    {actions && <div className="actions">{actions}</div>}</header>
}

export function Panel({ title, subtitle, actions, children }: { title: string; subtitle?: string; actions?: ReactNode; children: ReactNode }) {
  const { t } = useTranslation()
  return <section className="panel"><header className="panel-heading"><div><h2>{t(title)}</h2>{subtitle && <p>{t(subtitle)}</p>}</div>{actions}</header>{children}</section>
}

export function ErrorNotice({ error }: { error?: unknown }) {
  const { t } = useTranslation()
  if (!error) return null
  return <div role="alert" className="error"><CircleAlert size={17}/>{t(error instanceof Error ? error.message : 'Request failed.')}</div>
}

export function Waiting({ children, loading, error }: { children: ReactNode; loading?: boolean; error?: unknown }) {
  const { t } = useTranslation()
  if (loading) return <div className="skeleton" role="status" aria-label={t('Loading…')}/>
  if (error) return <ErrorNotice error={error}/>
  return children
}

export type Column = [string, string, ((row: Row) => ReactNode)?]
export function Table({ rows, columns }: { rows: Row[]; columns: Column[] }) {
  const { t } = useTranslation()
  if (!rows.length) return <div className="empty"><Layers size={24}/>{t('No records found.')}</div>
  return <div className="table-scroll"><table><thead><tr>{columns.map(([key, title]) => <th key={key} scope="col">{t(title)}</th>)}</tr></thead>
    <tbody>{rows.map((row, index) => <tr key={String(row.id ?? index)}>{columns.map(([key, , render]) =>
      <td key={key}>{render ? render(row) : (row[key] ?? '—')}</td>)}</tr>)}</tbody></table></div>
}

export function Field({ label, children }: { label: string; children: ReactNode }) {
  const { t } = useTranslation()
  return <label className="field"><span>{t(label)}</span>{children}</label>
}

export function WorkerSelect({ workers, value, change, all = false }: {
  workers: Worker[]; value: string; change: (value: string) => void; all?: boolean
}) {
  const { t } = useTranslation()
  return <Field label="Employee"><select value={value} onChange={event => change(event.target.value)} required={!all}>
    <option value="">{t(all ? 'All employees' : 'Choose employee')}</option>
    {workers.map(worker => <option key={worker.id} value={worker.id}>{worker.name} · {worker.code}</option>)}
  </select></Field>
}

export function TaskSelect({ tasks, value, change, defaultRate = false }: {
  tasks: Task[]; value: string; change: (value: string) => void; defaultRate?: boolean
}) {
  const { t, i18n } = useTranslation()
  return <Field label="Task"><select value={value} onChange={event => change(event.target.value)} required={!defaultRate}>
    <option value="">{t(defaultRate ? 'Employee default' : 'Choose task')}</option>
    {tasks.map(task => <option key={task.id} value={task.id}>{i18n.language === 'kn' && task.kannada_name || task.name}</option>)}
  </select></Field>
}

export function Pager({ page, count, size = 50, change }: { page: number; count: number; size?: number; change: (page: number) => void }) {
  const { t } = useTranslation()
  if (page === 0 && count < size) return null
  return <div className="pager"><button type="button" className="button secondary" disabled={page === 0} onClick={() => change(page - 1)}><ChevronLeft size={16}/>{t('Previous')}</button>
    <span>{page + 1}</span><button type="button" className="button secondary" disabled={count < size} onClick={() => change(page + 1)}>{t('Next')}<ChevronRight size={16}/></button></div>
}

export function Dialog({ title, close, children }: { title: string; close: () => void; children: ReactNode }) {
  const dialog = useRef<HTMLDialogElement>(null)
  const { t } = useTranslation()
  useEffect(() => { dialog.current?.showModal() }, [])
  return <dialog ref={dialog} onCancel={(event) => { event.preventDefault(); close() }} aria-label={t(title)}>
    <header><h2>{t(title)}</h2><button type="button" className="icon-button" aria-label={t('Cancel')} onClick={close}><X size={19}/></button></header>
    {children}
  </dialog>
}

export function Submit({ children = 'Save', busy }: { children?: string; busy?: boolean }) {
  const { t } = useTranslation()
  return <button className="button primary" type="submit" disabled={busy}>{t(busy ? 'Saving…' : children)}</button>
}
