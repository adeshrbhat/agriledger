import { Download, Pencil } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useParams } from 'react-router-dom'
import { ErrorNotice, Heading, Panel, Table, Waiting } from '../components/ui'
import { useWorkspace } from '../contexts/workspace'
import { useData, useSave } from '../hooks/data'
import { api, download, query, type Balance, type Row, type Worker } from '../services/api'
import { dateText, hours, money } from '../utils/format'
import { WorkerEditor } from './Employees'

export default function Profile() {
  const { t } = useTranslation()
  const { owner } = useWorkspace()
  const { id } = useParams()
  const route = '/employees/' + id
  const [editing, setEditing] = useState(false)
  const [exportError, setExportError] = useState<unknown>()
  const employee = useData<Worker>(route)
  const balance = useData<Balance>(route + '/balance', owner)
  const summary = useData<Row>('/reports/employee/' + id)
  const sessions = useData<Row[]>(query('/work-sessions', { employeeId: id }))
  const rates = useData<Row[]>(route + '/wage-rates', owner)
  const active = useSave((value: boolean) => api(route + '/status', 'PATCH', { active: value }))
  return <Waiting loading={employee.isPending} error={employee.error}>{employee.data && <>
    <Heading title={employee.data.name} subtitle={employee.data.code} actions={<>
      {owner && <button type="button" className="button secondary" onClick={() => setEditing(true)}><Pencil size={17}/>{t('Edit')}</button>}
      <Link className="button secondary" to={'/attendance?employee=' + id}>{t('Quick attendance')}</Link>
      {owner && <Link className="button primary" to={'/payments?employee=' + id}>{t('Record payment')}</Link>}
    </>}/>
    <Panel title="Employee details">
      <dl className="details"><div><dt>{t('Mobile number')}</dt><dd>{employee.data.mobile || '—'}</dd></div>
        <div><dt>{t('Joining date')}</dt><dd>{dateText(employee.data.joining_date)}</dd></div>
        <div><dt>{t('Address')}</dt><dd>{employee.data.address || '—'}</dd></div>
        <div><dt>{t('Status')}</dt><dd>{t(employee.data.active ? 'Active' : 'Inactive')}</dd></div></dl>
      {employee.data.notes && <p>{employee.data.notes}</p>}
      {owner && <button className="button secondary" disabled={active.isPending} onClick={() => {
        if (window.confirm(t(employee.data?.active ? 'Deactivate this employee?' : 'Activate this employee?'))) active.mutate(!employee.data?.active)
      }}>{t(employee.data.active ? 'Deactivate' : 'Activate')}</button>}
      <ErrorNotice error={active.error}/>
    </Panel>
    <Panel title="Work summary"><Waiting loading={summary.isPending} error={summary.error}>
      <dl className="details"><div><dt>{t('Working days')}</dt><dd>{summary.data?.working_days}</dd></div>
        <div><dt>{t('Work sessions')}</dt><dd>{summary.data?.sessions}</dd></div>
        <div><dt>{t('Working time')}</dt><dd>{hours(summary.data?.paid_minutes)}</dd></div></dl>
    </Waiting></Panel>
    {owner && <Panel title="Financial ledger" actions={<Link to={'/ledger?employee=' + id} className="text-link">{t('View ledger')}</Link>}>
      <Waiting loading={balance.isPending} error={balance.error}><dl className="details">
        {([['Wages earned','earned'],['Total paid','paid'],['Current balance','balance'],['Advances recorded','advance_paid']] as const).map(([label,key]) => <div key={key}><dt>{t(label)}</dt><dd>{money(balance.data?.[key])}</dd></div>)}</dl></Waiting>
      <button type="button" className="button secondary" onClick={() => { setExportError(null); void download('/reports/employee/' + id + '/statement','employee-' + id + '-statement.csv').catch(setExportError) }}>
        <Download size={17}/>{t('Download statement')}</button><ErrorNotice error={exportError}/>
    </Panel>}
    <Panel title="Recent attendance"><Waiting loading={sessions.isPending} error={sessions.error}><Table rows={sessions.data ?? []} columns={[
      ['work_date','Date', row => dateText(row.work_date)], ['task','Task'], ['start_time','Start time'],
      ['end_time','End time'], ['paid_minutes','Working time', row => row.paid_minutes == null ? t('Open') : hours(row.paid_minutes)],
    ]}/></Waiting></Panel>
    {owner && <Panel title="Rate history" actions={<Link className="text-link" to={'/tasks?employee=' + id}>{t('Tasks & rates')}</Link>}>
      <Waiting loading={rates.isPending} error={rates.error}><Table rows={rates.data ?? []} columns={[
        ['task','Task', row => row.task || t('Employee default')],['effective_date','Effective date', row => dateText(row.effective_date)],
        ['rate','Hourly rate', row => money(row.rate)],
      ]}/></Waiting></Panel>}
    {editing && <WorkerEditor worker={employee.data} today={employee.data.joining_date} close={() => setEditing(false)}/>}
  </>}</Waiting>
}
