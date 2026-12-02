import { ArrowDownToLine, CalendarCheck, Clock3, IndianRupee, Plus, Users, Wallet, Wheat } from 'lucide-react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { Area, AreaChart, Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { Field, Heading, Panel, Table, Waiting } from '../components/ui'
import { useWorkspace } from '../contexts/workspace'
import { useData, useFarm } from '../hooks/data'
import { query, type Row } from '../services/api'
import { dateText, hours, money } from '../utils/format'
import { useState } from 'react'
import { dates, type Preset } from '../utils/periods'

type DashboardData = {
  active_employees: number; present: number; absent: number; open_sessions: number; paid_minutes: number
  today_earned?: number; outstanding?: number; advances?: number; month_earned?: number; month_paid?: number
  attendance: Row[]; expenses?: Row[]; task_expenses?: Row[]; recent_attendance: Row[]; recent_payments?: Row[]
}

export default function Dashboard() {
  const { t, i18n } = useTranslation()
  const { owner } = useWorkspace()
  const result = useData<DashboardData>('/dashboard/summary')
  const d = result.data
  const tiles = owner ? [
    { title: 'Active employees', value: d?.active_employees, note: t('Present today') + ' · ' + (d?.present ?? 0), icon: Users, color: 'mint' },
    { title: 'Labour cost this month', value: money(d?.month_earned), note: t('Earned today') + ' · ' + money(d?.today_earned), icon: Wheat, color: 'sand' },
    { title: 'Paid this month', value: money(d?.month_paid), note: t('Net payments after reversals'), icon: Wallet, color: 'blue' },
    { title: 'Outstanding wages', value: money(d?.outstanding), note: t('Advance balances') + ' · ' + money(d?.advances), icon: IndianRupee, color: 'rose' },
  ] : [
    { title: 'Active employees', value: d?.active_employees, icon: Users, color: 'mint' },
    { title: 'Present today', value: d?.present, icon: CalendarCheck, color: 'sand' },
    { title: 'Open sessions', value: d?.open_sessions, icon: Clock3, color: 'blue' },
    { title: 'Hours today', value: hours(d?.paid_minutes), icon: Clock3, color: 'rose' },
  ]
  const chartDate = (value: string) => value.slice(8, 10) + '/' + value.slice(5, 7)
  return <>
    <Heading title="Farm overview" subtitle="Track attendance, wages and payments across your farm." actions={<>
      <Link className="button secondary" to="/attendance"><Plus size={18}/>{t('Quick attendance')}</Link>
      {owner && <Link className="button primary" to="/payments"><Wallet size={18}/>{t('Record payment')}</Link>}
    </>}/>
    {owner&&<BusinessHighlights/>}
    <Waiting loading={result.isPending} error={result.error}>
      {d && <>
        <div className="metrics">{tiles.map(({ title, value, icon: Icon, color, ...extra }) =>
          <section className="metric" key={title}><div className={'metric-icon ' + color}><Icon size={20}/></div>
            <h2>{t(title)}</h2><strong>{value}</strong>{'note' in extra && <p>{extra.note}</p>}</section>)}</div>
        <div className="dashboard-grid">
          <Panel title={owner ? 'Labour expenses' : 'Attendance'} subtitle="Last 7 days">
            <div className="chart">
              <ResponsiveContainer width="100%" height="100%" minWidth={0}>
                <AreaChart data={owner ? d.expenses : d.attendance} margin={{ top: 12, right: 12, left: 0, bottom: 0 }}>
                  <CartesianGrid vertical={false} stroke="var(--line)" strokeDasharray="3 4"/>
                  <XAxis dataKey="date" tickFormatter={chartDate} tickLine={false} axisLine={false} tickMargin={10}/>
                  <YAxis width={55} tickLine={false} axisLine={false} allowDecimals={owner} />
                  <Tooltip labelFormatter={(value) => dateText(value)} formatter={(value, name) => [owner ? money(value) : value, t(String(name))]}/>
                  <Area type="monotone" dataKey={owner ? 'wages' : 'workers'} name={owner ? 'Wages earned' : 'Present today'}
                    stroke="var(--chart-green)" strokeWidth={2.5} fill="var(--chart-fill)" isAnimationActive={false}/>
                  {owner && <Area type="monotone" dataKey="payments" name="Payments" stroke="#af8038" fill="transparent" strokeWidth={2} isAnimationActive={false}/>}
                </AreaChart>
              </ResponsiveContainer>
            </div>
            {owner && <div className="legend"><span>{t('Wages earned')}</span><span>{t('Payments')}</span></div>}
          </Panel>
          <Panel title="Attendance" subtitle="Today">
            <div className="today-list">
              {[['Present today', d.present], ['Absent today', d.absent], ['Open sessions', d.open_sessions], ['Hours today', hours(d.paid_minutes)]].map(([label, value]) =>
                <div key={label}><span>{t(String(label))}</span><strong>{value}</strong></div>)}
            </div>
            <Link className="text-link" to="/attendance">{t('View attendance')}</Link>
          </Panel>
        </div>
        <div className="dashboard-grid">
          <Panel title="Recent attendance"><Table rows={d.recent_attendance} columns={[
            ['employee','Employee'],['task','Task'], ['work_date','Date', row => dateText(row.work_date)],
            ['paid_minutes','Working time', row => row.paid_minutes == null ? t('Open') : hours(row.paid_minutes)],
          ]}/></Panel>
          {owner && <Panel title="Task expenditure">
            {d.task_expenses?.length ? <div className="task-bars"><ResponsiveContainer width="100%" height={170}>
              <BarChart data={d.task_expenses.slice(0, 4).map(row => ({ ...row, task: i18n.language === 'kn' && row.kannada_name || row.task }))} layout="vertical">
                <XAxis hide type="number"/><YAxis type="category" dataKey="task" width={120} tickLine={false} axisLine={false}/>
                <Tooltip formatter={value => [money(value), t('Wages earned')]}/><Bar dataKey="wages" fill="var(--chart-green)" radius={[0,5,5,0]} isAnimationActive={false}/>
              </BarChart>
            </ResponsiveContainer></div> : <Table rows={[]} columns={[]}/>}
          </Panel>}
        </div>
        {owner && <Panel title="Recent payments" actions={<Link className="text-link" to="/payments"><ArrowDownToLine size={16}/>{t('Payment history')}</Link>}>
          <Table rows={d.recent_payments ?? []} columns={[['employee','Employee'],['payment_date','Date', row => dateText(row.payment_date)],
            ['method','Method', row => t(String(row.method))],['amount','Amount', row => money(row.amount)]]}/>
        </Panel>}
      </>}
    </Waiting>
  </>
}

function BusinessHighlights() {
  const {t}=useTranslation()
  const today=useFarm().data?.today
  const [preset,setPreset]=useState<Preset>('This month')
  const [customFrom,setCustomFrom]=useState('')
  const [customTo,setCustomTo]=useState('')
  const custom=preset==='Custom dates'
  const range=custom ? {from:customFrom,to:customTo} : today ? dates(preset,today) : {from:'',to:''}
  const overview=useData<Row>(query('/business/overview',range),Boolean(range.from&&range.to))
  return <Panel title="Plantation finances" actions={<div className="actions">
    <Link className="text-link" to="/finance?entry=EXPENSE">{t('Add expense')}</Link>
    <Link className="text-link" to="/finance?entry=INCOME">{t('Add income')}</Link>
    <Link className="text-link" to="/inventory?entry=CONSUME">{t('Record stock usage')}</Link>
    <Link className="text-link" to="/statements">{t('Statements & Downloads')}</Link>
  </div>}>
    <div className="filters"><Field label="Date range"><select value={preset} onChange={event=>setPreset(event.target.value as Preset)}>
      {['Today','Yesterday','This week','Last week','This month','Last month','This quarter','This calendar year','Current financial year','Custom dates']
        .map(value=><option key={value} value={value}>{t(value)}</option>)}
    </select></Field>
    {custom&&<><Field label="From"><input type="date" value={customFrom} max={customTo||today} onChange={event=>setCustomFrom(event.target.value)}/></Field>
      <Field label="To"><input type="date" value={customTo} min={customFrom} max={today} onChange={event=>setCustomTo(event.target.value)}/></Field></>}</div>
    <Waiting loading={Boolean(range.from&&range.to)&&overview.isPending} error={overview.error}>{overview.data&&<div className="metrics">
      {([['Operating income','income'],['Net profit','profit'],['Cash balance','cash'],['Inventory value','stock_value']] as const)
        .map(([label,key])=><div className="metric" key={key}><h2>{t(label)}</h2><strong>{money(overview.data?.[key])}</strong></div>)}
    </div>}</Waiting>
  </Panel>
}
