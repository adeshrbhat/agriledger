import { Plus } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import { Dialog, ErrorNotice, Field, Heading, Pager, Panel, Submit, Table, Waiting, type Column } from '../components/ui'
import { useWorkspace } from '../contexts/workspace'
import { useData, useFarm, useSave } from '../hooks/data'
import { api, query, type Worker } from '../services/api'
import { money } from '../utils/format'

export function WorkerEditor({ worker, close, today }: { worker?: Worker; close: () => void; today: string }) {
  const save = useSave(async (data: FormData) => api(worker ? '/employees/' + worker.id : '/employees',
    worker ? 'PUT' : 'POST', Object.fromEntries(data)), close)
  const { t } = useTranslation()
  return <Dialog title={worker ? 'Edit employee' : 'Add employee'} close={close}><form onSubmit={event => {
    event.preventDefault()
    save.mutate(new FormData(event.currentTarget))
  }}>
    <Field label="Name"><input autoFocus required name="name" maxLength={120} defaultValue={worker?.name}/></Field>
    <div className="form-grid"><Field label="Mobile number"><input name="mobile" type="tel" maxLength={24} defaultValue={String(worker?.mobile ?? '')}/></Field>
      <Field label="Joining date"><input type="date" name="joiningDate" required defaultValue={worker?.joining_date ?? today}/></Field></div>
    {!worker && <Field label="Default hourly rate"><input type="number" inputMode="decimal" name="defaultRate" step="0.01" min="0" required/></Field>}
    <Field label="Address"><input name="address" maxLength={300} defaultValue={String(worker?.address ?? '')}/></Field>
    <Field label="Notes"><textarea name="notes" maxLength={500} defaultValue={String(worker?.notes ?? '')}/></Field>
    <ErrorNotice error={save.error}/><div className="actions"><Submit busy={save.isPending}/><button type="button" className="button secondary" onClick={close}>{t('Cancel')}</button></div>
  </form></Dialog>
}

export function WorkerStatusButton({ worker }: { worker: Worker }) {
  const { t } = useTranslation()
  const save = useSave((active: boolean) => api('/employees/' + worker.id + '/status', 'PATCH', { active }))
  return <>
    <button type="button" className="text-link" disabled={save.isPending} onClick={() => {
      const message = worker.active ? 'Remove this employee from active lists? Their records will remain available.' : 'Restore this employee?'
      if (window.confirm(t(message))) save.mutate(!worker.active)
    }}>{t(worker.active ? 'Remove employee' : 'Restore employee')}</button>
    <ErrorNotice error={save.error}/>
  </>
}

export default function Employees() {
  const { t } = useTranslation()
  const { owner } = useWorkspace()
  const farm = useFarm()
  const [editing, setEditing] = useState(false)
  const [search, setSearch] = useState('')
  const [active, setActive] = useState('true')
  const [page, setPage] = useState(0)
  const data = useData<Worker[]>(query('/employees', { search, active, page, size: 20 }))
  function searchWorkers(event: FormEvent<HTMLInputElement>) { setSearch(event.currentTarget.value); setPage(0) }
  return <>
    <Heading title="Employees" subtitle="Manage worker profiles and view outstanding wages." actions={owner && <button type="button" className="button primary" disabled={!farm.data} onClick={() => setEditing(true)}><Plus size={18}/>{t('Add employee')}</button>}/>
    <Panel title={active === 'true' ? 'Active employees' : active === 'false' ? 'Removed employees' : 'All employees'}>
      <div className="filters"><Field label="Search by name or code"><input type="search" value={search} onInput={searchWorkers} maxLength={120}/></Field>
        <Field label="Status"><select value={active} onChange={event => { setActive(event.target.value); setPage(0) }}>
          <option value="true">{t('Active')}</option><option value="false">{t('Removed')}</option><option value="">{t('All statuses')}</option>
        </select></Field></div>
      <Waiting loading={data.isPending} error={data.error}><Table rows={data.data ?? []} columns={[
        ['name','Name', row => <Link className="text-link" to={'/employees/' + row.id}>{row.name}</Link>],
        ['code','Employee code'], ['mobile','Mobile number', row => String(row.mobile || '—')],
        ['active','Status', row => <span className={'badge ' + (row.active ? 'live' : '')}>{t(row.active ? 'Active' : 'Removed')}</span>],
        ...(owner ? [
          ['balance','Current balance', row => money(row.balance)] as Column,
          ['actions','', row => <WorkerStatusButton worker={row as Worker}/>] as Column,
        ] : []),
      ]}/><Pager page={page} size={20} count={data.data?.length ?? 0} change={setPage}/></Waiting>
    </Panel>
    {editing && farm.data && <WorkerEditor today={farm.data.today} close={() => setEditing(false)}/>}
  </>
}
