import { Download, Printer } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { CartesianGrid, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { ErrorNotice, Field, Heading, Pager, Panel, Table, Waiting, type Column } from '../components/ui'
import { useWorkspace } from '../contexts/workspace'
import { useData, useFarm } from '../hooks/data'
import { download, query, type Row } from '../services/api'
import { dateText, hours, money } from '../utils/format'

const columns: Record<string, [string, string, ('money' | 'date' | 'hours' | 'status')?][]> = {
  attendance: [['work_date','Date','date'],['employee','Employee'],['status','Status','status'],['minutes','Working time','hours']],
  wages: [['employee','Employee'],['wages','Wages earned','money']],
  payments: [['payment_date','Date','date'],['employee','Employee'],['method','Method','status'],['amount','Amount','money'],
    ['advance_amount','Advance','money'],['reversed','Status','status']],
  'outstanding-balances': [['employee','Employee'],['balance','Current balance','money']],
  'task-costs': [['task','Task'],['minutes','Working time','hours'],['wages','Wages earned','money']],
  expenses: [['date','Date','date'],['wages','Wages earned','money'],['payments','Payments','money']],
}
const choices = [['attendance','Attendance'],['wages','Wages earned'],['payments','Payments'],['outstanding-balances','Outstanding balances'],
  ['task-costs','Task expenditure'],['expenses','Labour expenses']]

export default function Reports() {
  const { t } = useTranslation()
  const { owner } = useWorkspace()
  const farm = useFarm()
  const [name, setName] = useState('attendance')
  const [start, setStart] = useState('')
  const [end, setEnd] = useState('')
  const [page, setPage] = useState(0)
  const [failure, setFailure] = useState<unknown>()
  const [showAnalytics, setAnalytics] = useState(false)
  const from = start || (farm.data?.today ? farm.data.today.slice(0,7) + '-01' : '')
  const to = end || farm.data?.today || ''
  const path = '/reports/' + name
  const report = useData<Row[]>(query(path, { from, to, page }), Boolean(from && to))
  const analytics = useData<{ anomalies: Row[]; worker_days: number; wage_paise: number; payment_paise: number; outstanding_paise: number }>(
    query('/analytics/summary', { from, to }), owner && showAnalytics)
  const spec: Column[] = columns[name].map(([key,label,kind]) => [key,label,row => {
    if (kind === 'date') return dateText(row[key])
    if (kind === 'money') return money(row[key])
    if (kind === 'hours') return hours(row[key])
    if (kind === 'status') return key === 'reversed' ? (row[key] ? t('Reversed') : '—') : t(String(row[key]))
    return row[key] ?? '—'
  }])
  return <>
    <Heading title="Reports" subtitle="Review attendance, expenses and balances over the dates you choose."/>
    <Panel title="Farm reports" actions={<div className="actions"><button className="button secondary" onClick={() => {
      setFailure(null); void download(query(path,{ from,to,format:'csv' }), 'agriledger-' + name + '.csv').catch(setFailure)
    }}><Download size={16}/>{t('Download CSV')}</button><button className="button secondary" onClick={() => window.print()}>
      <Printer size={16}/>{t('Print report')}</button></div>}>
      <div className="filters"><Field label="Type"><select value={name} onChange={event => { setName(event.target.value); setPage(0) }}>
        {(owner ? choices : choices.slice(0, 1)).map(([value,label]) => <option key={value} value={value}>{t(label)}</option>)}
      </select></Field>
        <Field label="From"><input type="date" value={from} onChange={event => { setStart(event.target.value); setPage(0) }}/></Field>
        <Field label="To"><input type="date" value={to} min={from} onChange={event => { setEnd(event.target.value); setPage(0) }}/></Field></div>
      <ErrorNotice error={failure ?? farm.error}/>
      <Waiting loading={report.isPending && !farm.error} error={report.error}>
        {name === 'expenses' && Boolean(report.data?.length) && <div className="chart"><ResponsiveContainer width="100%" height="100%">
          <LineChart data={report.data}><CartesianGrid vertical={false} stroke="var(--line)"/>
            <XAxis dataKey="date" tickFormatter={dateText}/><YAxis width={52}/><Tooltip labelFormatter={dateText} formatter={value => money(value)}/>
            <Line dataKey="wages" name={t('Wages earned')} stroke="var(--chart-green)" dot={false}/><Line dataKey="payments" name={t('Payments')} stroke="#af8038" dot={false}/>
          </LineChart></ResponsiveContainer></div>}
        <Table rows={report.data ?? []} columns={spec}/>{!['expenses','task-costs'].includes(name) &&
          <Pager page={page} count={report.data?.length ?? 0} change={setPage}/>}
      </Waiting>
    </Panel>
    {owner && <Panel title="Analytics review" actions={<button className="button secondary" onClick={() => setAnalytics(!showAnalytics)}>
      {t(showAnalytics ? 'Hide analytics' : 'Run analytics')}</button>}>
      {showAnalytics && <Waiting loading={analytics.isPending} error={analytics.error}>{analytics.data && <>
        <dl className="details"><div><dt>{t('Worker days')}</dt><dd>{analytics.data.worker_days}</dd></div>
          <div><dt>{t('Wages earned')}</dt><dd>{money(analytics.data.wage_paise / 100)}</dd></div>
          <div><dt>{t('Total paid')}</dt><dd>{money(analytics.data.payment_paise / 100)}</dd></div>
          <div><dt>{t('Outstanding wages')}</dt><dd>{money(analytics.data.outstanding_paise / 100)}</dd></div></dl>
        <p>{t('Review these flags against the original payments.')}</p>
        <Table rows={analytics.data.anomalies} columns={[['id','Payment ID'],['employee_id','Employee ID'],['date','Date',row => dateText(row.date)],
          ['flag','Reason',row => t(row.flag === 'POSSIBLE_DUPLICATE' ? 'Possible duplicate' : 'Unusual amount')]]}/>
      </>}</Waiting>}
    </Panel>}
  </>
}
