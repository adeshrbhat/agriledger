import { Download, Plus } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useSearchParams } from 'react-router-dom'
import { Dialog, ErrorNotice, Field, Heading, Pager, Panel, Submit, Table, Waiting, WorkerSelect } from '../components/ui'
import { useData, useFarm, useSave, useWorkers } from '../hooks/data'
import { api, download, query, type Balance, type Row } from '../services/api'
import { dateText, money } from '../utils/format'

export default function Ledger() {
  const { t } = useTranslation()
  const [params, setParams] = useSearchParams()
  const [from, setFrom] = useState('')
  const [to, setTo] = useState('')
  const [page, setPage] = useState(0)
  const [adding, setAdding] = useState(false)
  const [failure, setFailure] = useState<unknown>()
  const worker = params.get('employee') ?? ''
  const choose = (value: string) => { setParams(value ? { employee: value } : {}); setPage(0) }
  const workers = useWorkers()
  const farm = useFarm()
  const path = '/employees/' + worker
  const statement = useData<Row[]>(query(path + '/ledger', { from, to, page }), Boolean(worker))
  const balance = useData<Balance>(path + '/balance', Boolean(worker))
  const overview = useData<Row[]>(query('/reports/outstanding-balances', { page }), !worker)
  return <>
    <Heading title="Financial ledger" subtitle="View every wage credit, payment, reversal and running balance."/>
    <Panel title={worker ? 'Employee statement' : 'Outstanding balances'} actions={worker && <>
      <button className="button secondary" disabled={!farm.data} onClick={() => setAdding(true)}><Plus size={16}/>{t('Adjustment')}</button>
      <button className="button secondary" onClick={() => { setFailure(null); void download('/reports/employee/' + worker + '/statement','employee-' + worker + '-statement.csv').catch(setFailure) }}>
        <Download size={16}/>{t('Download statement')}</button>
    </>}>
      <div className="filters">
        <WorkerSelect workers={workers.data ?? []} value={worker} change={choose} all/>
        {worker && <><Field label="From"><input type="date" value={from} onChange={event => { setFrom(event.target.value); setPage(0) }}/></Field>
          <Field label="To"><input type="date" min={from} value={to} onChange={event => { setTo(event.target.value); setPage(0) }}/></Field></>}
      </div>
      <ErrorNotice error={failure ?? workers.error}/>
      {worker ? <>
        <Waiting loading={balance.isPending} error={balance.error}><dl className="details">
          {([['Wages earned','earned'],['Total paid','paid'],['Current balance','balance'],['Opening and adjustments','other']] as const).map(([label,key]) =>
            <div key={key}><dt>{t(label)}</dt><dd>{money(balance.data?.[key])}</dd></div>)}
        </dl></Waiting>
        <Waiting loading={statement.isPending} error={statement.error}><Table rows={statement.data ?? []} columns={[
          ['entry_date','Date', row => dateText(row.entry_date)], ['kind','Type', row => t(String(row.kind))],
          ['amount','Amount', row => <span className={Number(row.amount) < 0 ? 'debit' : 'credit'}>{money(row.amount)}</span>],
          ['balance','Running balance', row => money(row.balance)],
          ['reference','Reference', row => row.payment_id ? 'Payment #' + row.payment_id : row.session_id ? 'Session #' + row.session_id : '—'],
          ['reason','Reason', row => row.reason || '—'],
        ]}/><Pager page={page} count={statement.data?.length ?? 0} change={setPage}/></Waiting>
      </> : <Waiting loading={overview.isPending} error={overview.error}><Table rows={overview.data ?? []} columns={[
        ['employee','Employee', row => <Link className="text-link" to={'/ledger?employee=' + row.id}>{row.employee}</Link>],
        ['active','Status', row => t(row.active ? 'Active' : 'Inactive')],
        ['balance','Current balance', row => money(row.balance)],
      ]}/><Pager page={page} count={overview.data?.length ?? 0} change={setPage}/></Waiting>}
    </Panel>
    {adding && farm.data && <Adjustment path={path} today={farm.data.today} close={() => setAdding(false)}/>}
  </>
}

function Adjustment({ path, today, close }: { path: string; today: string; close: () => void }) {
  const { t } = useTranslation()
  const [requestKey] = useState(() => crypto.randomUUID())
  const save = useSave((data: FormData) => api(path + '/ledger/adjustments', 'POST', {
    date: data.get('date'), amount: data.get('amount'), reason: data.get('reason'), opening: data.get('kind') === 'OPENING', requestKey,
  }), close)
  return <Dialog title="Adjustment" close={close}><form onSubmit={event => { event.preventDefault(); save.mutate(new FormData(event.currentTarget)) }}>
    <Field label="Type"><select name="kind"><option value="ADJUSTMENT">{t('ADJUSTMENT')}</option><option value="OPENING">{t('OPENING')}</option></select></Field>
    <Field label="Date"><input type="date" name="date" defaultValue={today} max={today} required/></Field>
    <Field label="Amount"><input type="number" inputMode="decimal" step="0.01" name="amount" required/></Field>
    <Field label="Reason"><textarea name="reason" maxLength={500} required/></Field>
    <ErrorNotice error={save.error}/><Submit busy={save.isPending}/>
  </form></Dialog>
}
