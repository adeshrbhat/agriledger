import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import { CatalogForm, DateField, Picker, PlantationFields, TextField, currency, dated, formValues } from '../components/business'
import { ErrorNotice, Field, Heading, Pager, Panel, Table, Waiting } from '../components/ui'
import { useWorkspace } from '../contexts/workspace'
import { useData, useFarm, useSave, useTasks, useWorkers } from '../hooks/data'
import { api, query, type Row } from '../services/api'

export default function WorkPlanning() {
  const {t}=useTranslation()
  const {owner}=useWorkspace()
  const farm=useFarm()
  const workers=useWorkers(true)
  const tasks=useTasks()
  const plantations=useData<Row[]>('/business/plantations',owner)
  const blocks=useData<Row[]>('/business/blocks',owner)
  const [page,setPage]=useState(0)
  const [tab,setTab]=useState('Assignments')
  const assignments=useData<Row[]>(query('/business/assignments',{page}))
  const changeStatus=useSave((entry:{id:string;status:string})=>api('/business/assignments/'+entry.id+'/status','PATCH',{status:entry.status}))
  return <>
    <Heading title="Work planning" actions={<Link to="/attendance" className="button secondary">{t('Quick attendance')}</Link>}/>
    {owner&&<div className="tabs">{['Assignments','Payroll'].map(label=><button type="button" className={tab===label?'selected':''}
      key={label} onClick={()=>setTab(label)}>{t(label)}</button>)}</div>}
    {tab==='Assignments'&&<>
      <Panel title="Assign work">
        <ErrorNotice error={workers.error??tasks.error??plantations.error??blocks.error}/>
        <CatalogForm endpoint="/business/assignments" values={form=>{
          const {plantationId,blockId,...data}=formValues(form)
          return {...data,scope:{plantationId,blockId}}
        }}>
          <Picker label="Employee" name="employeeId" rows={workers.data??[]} required/>
          <Picker label="Task" name="taskId" rows={(tasks.data??[]).filter(task=>task.active)} required/>
          <DateField label="Date" name="date" value={farm.data?.today}/>
          {owner&&<PlantationFields plantations={plantations.data??[]} blocks={blocks.data??[]}/>}
          <TextField label="Notes" name="notes" limit={500}/>
        </CatalogForm>
      </Panel>
      <Panel title="Assignments">
        <ErrorNotice error={changeStatus.error}/>
        <Waiting loading={assignments.isPending} error={assignments.error}><Table rows={assignments.data??[]} columns={[
          dated('work_date'),['employee','Employee'],['task','Task'],['plantation','Plantation'],['block','Block'],['notes','Notes'],
          ['status','Status',row=>['COMPLETED','CANCELLED'].includes(String(row.status))?t(String(row.status)):
            <select aria-label={t('Assignment status')} value={String(row.status)} disabled={changeStatus.isPending}
              onChange={event=>changeStatus.mutate({id:String(row.id),status:event.target.value})}>
              {[String(row.status),...(row.status==='SCHEDULED'?['IN_PROGRESS']:[]),'COMPLETED','CANCELLED'].map(status=>
                <option key={status} value={status}>{t(status)}</option>)}
            </select>],
        ]}/></Waiting>
        <Pager page={page} count={assignments.data?.length??0} change={setPage}/>
      </Panel>
    </>}
    {tab==='Payroll'&&owner&&<Payroll today={farm.data?.today}/>}
  </>
}

function Payroll({today}: {today?:string}) {
  const {t}=useTranslation()
  const [from,setFrom]=useState('')
  const [to,setTo]=useState('')
  const [page,setPage]=useState(0)
  const [key,setKey]=useState(()=>crypto.randomUUID())
  const start=from||(today?today.slice(0,7)+'-01':'')
  const end=to||today||''
  const preview=useData<Row[]>(query('/business/payroll/preview',{from:start,to:end}),Boolean(start&&end))
  const history=useData<Row[]>(query('/business/payroll',{page}))
  const approve=useSave(()=>api('/business/payroll/approve','POST',{from:start,to:end,requestKey:key}),()=>setKey(crypto.randomUUID()))
  return <>
    <Panel title="Payroll preview">
      <div className="filters">
        <Field label="From"><input type="date" value={start} max={end} onChange={event=>{setFrom(event.target.value);setKey(crypto.randomUUID())}}/></Field>
        <Field label="To"><input type="date" value={end} min={start} max={today} onChange={event=>{setTo(event.target.value);setKey(crypto.randomUUID())}}/></Field>
      </div>
      <p>{t('Attendance already posts wage liabilities. Approval groups earnings entries into a payroll run for review.')}</p>
      <Waiting loading={preview.isPending} error={preview.error}><Table rows={preview.data??[]} columns={[
        ['employee','Employee'],['entries','Entries'],currency('wages','Wages earned'),
      ]}/></Waiting>
      <ErrorNotice error={approve.error}/>
      <div className="actions">
        <button type="button" className="button primary" disabled={approve.isPending||!preview.data?.length} onClick={()=>{
          if(window.confirm(t('Approve this payroll period?')))approve.mutate(undefined)
        }}>{t('Approve payroll')}</button>
        <Link to="/payments" className="button secondary">{t('Pay labour')}</Link>
      </div>
    </Panel>
    <Panel title="Approved payroll" actions={<Link to="/statements" className="text-link">{t('Statements & Downloads')}</Link>}>
      <Waiting loading={history.isPending} error={history.error}><Table rows={history.data??[]} columns={[
        ['id','Payroll run'],dated('from_date','From'),dated('to_date','To'),['workers','Employees'],currency('wages','Approved wages'),
      ]}/></Waiting>
      <Pager page={page} count={history.data?.length??0} change={setPage}/>
    </Panel>
  </>
}
