import { CalendarDays, Clock3, Plus } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { useSearchParams } from 'react-router-dom'
import { Dialog, ErrorNotice, Field, Heading, Panel, Pager, Submit, Table, TaskSelect, Waiting, WorkerSelect, type Column } from '../components/ui'
import { PlantationFields } from '../components/business'
import { useWorkspace } from '../contexts/workspace'
import { useAttendanceQueue } from '../hooks/attendanceQueue'
import { useData, useFarm, useSave, useTasks, useWorkers } from '../hooks/data'
import { api, query, type Row, type Task } from '../services/api'
import type { Draft } from '../services/attendanceDrafts'
import { dateText, hours, money } from '../utils/format'

function workScope(data:FormData) {
  const plantationId=Number(data.get('plantationId'))
  const blockId=Number(data.get('blockId'))
  return plantationId ? {plantationId,blockId:blockId||undefined} : undefined
}

function dayOffset(date: string, days: number) {
  const result = new Date(date + 'T00:00:00Z')
  result.setUTCDate(result.getUTCDate() + days)
  return result.toISOString().slice(0, 10)
}

export default function Attendance() {
  const { owner } = useWorkspace()
  const { t, i18n } = useTranslation()
  const farm = useFarm()
  const workers = useWorkers(true)
  const tasks = useTasks()
  const plantations=useData<Row[]>('/business/plantations',owner)
  const blocks=useData<Row[]>('/business/blocks',owner)
  const offline = useAttendanceQueue()
  const [params] = useSearchParams()
  const [worker, setWorker] = useState(params.get('employee') ?? '')
  const [task, setTask] = useState('')
  const [selected, setSelected] = useState('')
  const [mode, setMode] = useState('manual')
  const [view, setView] = useState('day')
  const [page, setPage] = useState(0)
  const [key, setKey] = useState(() => crypto.randomUUID())
  const [drafts, setDrafts] = useState<Draft[]>([])
  const [preview, setPreview] = useState<Row>()
  const [previewError, setPreviewError] = useState<unknown>()
  const [edit, setEdit] = useState<{ row: Row; correction: boolean }>()
  const date = selected || farm.data?.today || ''
  const month = date && date.slice(0, 7)
  const from = !date ? '' : view === 'month' ? month + '-01' : view === 'week' ? dayOffset(date, -6) : date
  const to = view === 'month' && from ? dayOffset(dayOffset(from, 32).slice(0, 7) + '-01', -1) : date
  const sessions = useData<Row[]>(query('/work-sessions', { from, to, page }), Boolean(date))
  const status = useData<Row[]>(query('/attendance', { from: date, to: date }), Boolean(date))
  const monthly = useData<Row[]>(query('/dashboard/attendance', { from, to }), view === 'month' && Boolean(date))
  const save = useSave((item: Draft) => api('/work-sessions', 'POST', item), () => { setKey(crypto.randomUUID()); setPreview(undefined) })
  const bulk = useSave((items: Draft[]) => api('/attendance/bulk', 'POST', { sessions: items }), () => setDrafts([]))
  const live = useSave((data: FormData) => api('/work-sessions/clock-in', 'POST', { employeeId: Number(worker), taskId: Number(task), notes: data.get('notes'), scope:workScope(data) }))
  const setStatus = useSave((data: FormData) => api('/attendance/status', 'PUT', { employeeId: Number(worker), date, status: data.get('status') }))
  const quote = async (draft: Draft) => {
    try {
      setPreviewError(null)
      setPreview(await api<Row>(query('/work-sessions/quote', {
        employeeId: draft.employeeId, taskId: draft.taskId, date, start: draft.start, end: draft.end,
        breakMinutes: draft.breakMinutes, overrideRate: draft.overrideRate ?? undefined,
      })))
    } catch (error) { setPreview(undefined); setPreviewError(error) }
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const data = new FormData(event.currentTarget)
    if (mode === 'live') { if (offline.online) live.mutate(data); return }
    if (mode === 'status') { if (offline.online) setStatus.mutate(data); return }
    const draft = { employeeId: Number(worker), taskId: Number(task), date, start: String(data.get('start')), end: String(data.get('end')),
      breakMinutes: Number(data.get('breakMinutes')), notes: String(data.get('notes') ?? ''), requestKey: key,
      overrideRate: data.get('overrideRate') ? String(data.get('overrideRate')) : null, overrideReason: String(data.get('overrideReason') ?? ''), scope:workScope(data) }
    const action = (event.nativeEvent as SubmitEvent).submitter?.getAttribute('value')
    if (action === 'preview') { void quote(draft); return }
    if (action === 'queue') {
      if (drafts.length < 50) { setDrafts([...drafts, draft]); setKey(crypto.randomUUID()); setPreview(undefined) }
      return
    }
    if (offline.online) save.mutate(draft)
    else if (await offline.queue([draft])) setKey(crypto.randomUUID())
  }

  const activeTasks = tasks.data?.filter(item => item.active) ?? []
  const days = view === 'month' && date ? Array.from({ length: Number(to.slice(-2)) }, (_, index) => dayOffset(from, index)) : []
  return <>
    <Heading title="Attendance" subtitle="Log completed work, live sessions and daily attendance."/>
    <Panel title="Quick attendance" actions={<span className="tag"><CalendarDays size={15}/>{dateText(date)}</span>}>
      <ErrorNotice error={workers.error ?? tasks.error ?? farm.error ?? plantations.error ?? blocks.error}/>
      <div className="tabs">{[['manual','Manual entry'],['live','Clock-in'],['status','Status']].map(([value,label]) =>
        <button className={mode === value ? 'selected' : ''} key={value} onClick={() => { setMode(value); setPreview(undefined); setPreviewError(null) }}>{t(label)}</button>)}</div>
      <form onSubmit={event => void submit(event)} onChange={() => { setPreview(undefined); setPreviewError(null) }}>
        <div className="form-grid">
          <WorkerSelect workers={workers.data ?? []} value={worker} change={setWorker}/>
          {mode !== 'status' && <TaskSelect tasks={activeTasks} value={task} change={setTask}/>}
          {mode!=='status'&&owner&&Boolean(plantations.data?.length)&&<PlantationFields plantations={plantations.data??[]} blocks={blocks.data??[]}/>}
          {mode !== 'live' && <Field label="Date"><input type="date" value={date} max={farm.data?.today} required onChange={event => { setSelected(event.target.value); setPage(0) }}/></Field>}
          {mode === 'status' && <Field label="Status"><select name="status">{['PRESENT','ABSENT','HALF_DAY','LEAVE'].map(value => <option key={value} value={value}>{t(value)}</option>)}</select></Field>}
          {mode === 'manual' && <><Field label="Start time"><input type="time" name="start" defaultValue="08:00" required/></Field>
            <Field label="End time"><input type="time" name="end" defaultValue="11:00" required/></Field>
            <Field label="Unpaid break (minutes)"><input type="number" name="breakMinutes" min="0" max="1439" inputMode="numeric" defaultValue="0" required/></Field></>}
        </div>
        {mode !== 'status' && <Field label="Notes"><input name="notes" maxLength={500}/></Field>}
        {mode === 'manual' && owner && <details><summary>{t('Override hourly rate')}</summary><div className="form-grid">
          <Field label="Hourly rate"><input name="overrideRate" type="number" step="0.01" min="0" inputMode="decimal"/></Field>
          <Field label="Reason"><input name="overrideReason" maxLength={500}/></Field></div></details>}
        {preview && <p role="status" className="quote">{hours(preview.paid_minutes)} · {money(preview.hourly_rate)}/h · <strong>{money(preview.wages)}</strong></p>}
        <ErrorNotice error={previewError ?? (mode === 'manual' ? save.error : mode === 'live' ? live.error : setStatus.error)}/>
        <div className="actions">
          {offline.online ? <Submit busy={save.isPending || live.isPending || setStatus.isPending}>{mode === 'live' ? 'Clock in' : mode === 'status' ? 'Save' : 'Save session'}</Submit>
            : mode === 'manual' ? <Submit>Save offline draft</Submit> : <span>{t('Connect to save live sessions or attendance status.')}</span>}
          {mode === 'manual' && owner && offline.online && <button type="submit" value="preview" className="button secondary">{t('Preview wages')}</button>}
          {mode === 'manual' && <button type="submit" value="queue" className="button secondary" disabled={drafts.length >= 50}><Plus size={16}/>{t('Add to batch')}</button>}
        </div>
      </form>
      {drafts.length > 0 && <div className="batch"><h3>{t('Attendance batch')}</h3>
        {drafts.map(item => <div key={item.requestKey} className="batch-row"><span>{workers.data?.find(w => w.id === item.employeeId)?.name} · {dateText(item.date)} · {item.start}–{item.end}</span>
          <button className="text-link" disabled={bulk.isPending} onClick={() => setDrafts(drafts.filter(draft => draft.requestKey !== item.requestKey))}>{t('Remove')}</button></div>)}
        <ErrorNotice error={bulk.error}/><button className="button primary" disabled={bulk.isPending} onClick={async () => {
          if (offline.online) bulk.mutate(drafts)
          else if (await offline.queue(drafts)) setDrafts([])
        }}>{t(bulk.isPending ? 'Saving…' : offline.online ? 'Save batch' : 'Save offline drafts')} ({drafts.length})</button>
      </div>}
    </Panel>
    {(offline.items.length > 0 || !!offline.error || offline.syncing) && <Panel title="Pending attendance drafts"
      actions={<button className="button secondary" disabled={!offline.online || offline.syncing} onClick={() => void offline.sync(true)}>{t('Sync drafts')}</button>}>
      <ErrorNotice error={offline.error}/>
      {offline.syncing && <p role="status">{t('Syncing attendance…')}</p>}
      {offline.items.map(({ draft, issue, requestKey }) => <div className="batch-row" key={requestKey}>
        <div><strong>{workers.data?.find(item => item.id === draft.employeeId)?.name ?? '#' + draft.employeeId}</strong>
          <div>{dateText(draft.date)} · {draft.start}–{draft.end}</div>
          {issue ? <ErrorNotice error={new Error(issue)}/> : <small>{t('Waiting for server confirmation')}</small>}</div>
        <button className="text-link" disabled={offline.syncing} onClick={() => {
          if (window.confirm(t('Discard this local attendance draft?'))) void offline.discard(requestKey)
        }}>{t('Discard draft')}</button>
      </div>)}
    </Panel>}
    <Panel title="Work sessions" actions={<select aria-label={t('Attendance view')} value={view} onChange={event => { setView(event.target.value); setPage(0) }}>
      <option value="day">{t('Daily')}</option><option value="week">{t('Weekly')}</option><option value="month">{t('Monthly')}</option>
    </select>}>
      <div className="filters"><Field label="Date"><input type="date" value={date} max={farm.data?.today} onChange={event => { setSelected(event.target.value); setPage(0) }}/></Field></div>
      {view === 'month' && <Waiting loading={monthly.isPending} error={monthly.error}><div className="calendar">
        {days.map(day => <button key={day} className={day === date ? 'selected' : ''} onClick={() => { setSelected(day); setView('day'); setPage(0) }}>
          <strong>{Number(day.slice(-2))}</strong><span>{monthly.data?.find(row => row.date === day)?.workers ?? 0} {t('present')}</span></button>)}
      </div></Waiting>}
      <Waiting loading={sessions.isPending} error={sessions.error}><Table rows={sessions.data ?? []} columns={[
        ['employee','Employee'], ['task','Task', row => i18n.language === 'kn' && row.kannada_name || row.task],
        ...(owner&&Boolean(plantations.data?.length) ? [['plantation','Plantation'] as Column] : []),
        ['work_date','Date', row => dateText(row.work_date)], ['start_time','Start time', row => String(row.start_time).slice(0, 5)],
        ['end_time','End time', row => row.end_time ? String(row.end_time).slice(0, 5) : <span className="badge live">{t('Open')}</span>],
        ['paid_minutes','Working time', row => row.paid_minutes == null ? '—' : hours(row.paid_minutes)],
        ...(owner ? [['wages','Wages earned', row => row.wages == null ? '—' : money(row.wages)] as Column] : []),
        ['actions','', row => !row.end_time || owner ? <button className="text-link" onClick={() => setEdit({ row, correction: Boolean(row.end_time) })}>{t(row.end_time ? 'Edit attendance' : 'Clock out')}</button> : null],
      ]}/><Pager page={page} count={sessions.data?.length ?? 0} change={setPage}/></Waiting>
    </Panel>
    <Panel title="Daily attendance"><Waiting loading={status.isPending} error={status.error}><Table rows={status.data ?? []} columns={[
      ['employee','Employee'],['work_date','Date', row => dateText(row.work_date)], ['status','Status', row => t(String(row.status))],
    ]}/></Waiting></Panel>
    {edit && <SessionDialog {...edit} owner={owner} today={farm.data?.today} tasks={tasks.data ?? []} close={workDate => {
      if (workDate) { setSelected(workDate); setPage(0) }
      setEdit(undefined)
    }}/>}
  </>
}

function SessionDialog({ row, correction, owner, today, tasks, close }: {
  row: Row; correction: boolean; owner: boolean; today?: string; tasks: Task[]; close: (workDate?: string) => void
}) {
  const { t } = useTranslation()
  const isOld = row.work_date !== today
  const [task, setTask] = useState(String(row.task_id))
  const save = useSave((data: FormData) => api<Row>('/work-sessions/' + row.id + (correction ? '/corrections' : '/clock-out'), 'POST', {
    end: data.get('end') || null, breakMinutes: Number(data.get('breakMinutes')), reason: data.get('reason'),
    ...(correction && { start: data.get('start'), date: data.get('date'), taskId: Number(task), notes: data.get('notes') }),
  }), result => close(correction ? String(result.work_date) : undefined))
  return <Dialog title={correction ? 'Edit attendance' : 'Clock out'} close={() => close()}>
    <p>{row.employee} · {dateText(row.work_date)} · <Clock3 size={15} className="inline"/> {String(row.start_time).slice(0, 5)}</p>
    <form onSubmit={event => { event.preventDefault(); save.mutate(new FormData(event.currentTarget)) }}>
      {correction && <>
        <Field label="Date"><input type="date" name="date" required max={today} defaultValue={String(row.work_date)}/></Field>
        <TaskSelect tasks={tasks.filter(item => item.active || item.id === row.task_id)} value={task} change={setTask}/>
        <Field label="Start time"><input type="time" name="start" required defaultValue={String(row.start_time).slice(0, 5)}/></Field>
        <Field label="Notes"><input name="notes" maxLength={500} defaultValue={String(row.notes ?? '')}/></Field>
      </>}
      {(correction || owner) && <Field label="End time"><input type="time" name="end" required={correction || isOld} defaultValue={row.end_time ? String(row.end_time).slice(0, 5) : undefined}/></Field>}
      <Field label="Unpaid break (minutes)"><input name="breakMinutes" type="number" min="0" max="1439" inputMode="numeric" defaultValue={Number(row.break_minutes ?? 0)} required/></Field>
      {(correction || owner) && <Field label="Reason"><input name="reason" maxLength={500} required={correction || isOld}/></Field>}
      {isOld && !owner && <p>{t('An owner must close a session left open on an earlier date.')}</p>}
      <ErrorNotice error={save.error}/><Submit busy={save.isPending}/>
    </form>
  </Dialog>
}
