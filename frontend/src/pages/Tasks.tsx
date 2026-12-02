import { Plus } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { useSearchParams } from 'react-router-dom'
import { Dialog, ErrorNotice, Field, Heading, Panel, Submit, Table, TaskSelect, Waiting, WorkerSelect } from '../components/ui'
import { useData, useFarm, useSave, useTasks, useWorkers } from '../hooks/data'
import { api, type Row, type Task } from '../services/api'
import { dateText, money } from '../utils/format'

function TaskEditor({ task, close }: { task?: Task; close: () => void }) {
  const { t } = useTranslation()
  const save = useSave((data: FormData) => {
    const input = Object.fromEntries(data.entries())
    return api(task ? '/tasks/' + task.id : '/tasks', task ? 'PUT' : 'POST', {
      ...input, defaultRate: input.defaultRate || null, active: data.has('active'),
    })
  }, close)
  return <Dialog title={task ? 'Edit task' : 'Add task'} close={close}><form onSubmit={event => { event.preventDefault(); save.mutate(new FormData(event.currentTarget)) }}>
    <Field label="Name"><input autoFocus name="name" required maxLength={120} defaultValue={task?.name}/></Field>
    <Field label="Kannada name"><input name="kannadaName" maxLength={120} defaultValue={task?.kannada_name}/></Field>
    <Field label="Description"><textarea name="description" maxLength={500} defaultValue={String(task?.description ?? '')}/></Field>
    {!task && <Field label="Default hourly rate"><input name="defaultRate" type="number" min="0" step="0.01" inputMode="decimal"/></Field>}
    <label className="check"><input type="checkbox" name="active" defaultChecked={task?.active ?? true}/>{t('Active')}</label>
    <ErrorNotice error={save.error}/><Submit busy={save.isPending}/>
  </form></Dialog>
}

export default function Tasks() {
  const { t } = useTranslation()
  const [params] = useSearchParams()
  const [worker, setWorker] = useState(params.get('employee') ?? '')
  const [task, setTask] = useState('')
  const [mode, setMode] = useState(params.has('employee') ? 'employee' : 'task')
  const [edit, setEdit] = useState<Task | true>()
  const all = useTasks()
  const workers = useWorkers()
  const farm = useFarm()
  const endpoint = mode === 'employee' ? '/employees/' + worker + '/wage-rates' : '/tasks/' + task + '/wage-rates'
  const rates = useData<Row[]>(endpoint, Boolean(mode === 'employee' ? worker : task))
  const save = useSave((data: FormData) => api(endpoint, 'POST', {
    effectiveDate: data.get('effectiveDate'), rate: data.get('rate') || null, taskId: mode === 'employee' && task ? Number(task) : null,
  }))
  function submit(event: FormEvent<HTMLFormElement>) { event.preventDefault(); save.mutate(new FormData(event.currentTarget)) }
  return <>
    <Heading title="Tasks & rates" subtitle="Set dated rates for farm tasks and individual workers."
      actions={<button className="button primary" onClick={() => setEdit(true)}><Plus size={17}/>{t('Add task')}</button>}/>
    <Panel title="Agricultural tasks"><Waiting loading={all.isPending} error={all.error}><Table rows={all.data ?? []} columns={[
      ['name','Name'], ['kannada_name','Kannada name'],['active','Status', row => t(row.active ? 'Active' : 'Inactive')],
      ['edit','', row => <button className="text-link" onClick={() => { setTask(String(row.id)); setMode('task') }}>{t('Rate history')}</button>],
      ['actions','', row => <button className="text-link" onClick={() => setEdit(row as Task)}>{t('Edit')}</button>],
    ]}/></Waiting></Panel>
    <Panel title="Rate history">
      <ErrorNotice error={workers.error ?? farm.error}/>
      <form onSubmit={submit}>
        <div className="form-grid">
          <Field label="Type"><select value={mode} onChange={event => { setMode(event.target.value); setTask('') }}>
            <option value="task">{t('Default hourly rate')}</option><option value="employee">{t('Employee rate')}</option>
          </select></Field>
          {mode === 'employee' && <WorkerSelect workers={workers.data ?? []} value={worker} change={setWorker}/>}
          <TaskSelect tasks={all.data ?? []} value={task} change={setTask} defaultRate={mode === 'employee'}/>
          <Field label="Effective date"><input type="date" name="effectiveDate" required key={farm.data?.today} defaultValue={farm.data?.today}/></Field>
          <Field label="Hourly rate"><input type="number" name="rate" step="0.01" min="0" inputMode="decimal" required={mode === 'employee'}/></Field>
        </div>
        <ErrorNotice error={save.error}/><Submit busy={save.isPending}>Save rate</Submit>
      </form>
      {(mode === 'employee' ? worker : task) && <Waiting loading={rates.isPending} error={rates.error}>
        <Table rows={rates.data ?? []} columns={[
          ['task','Task', row => row.task || t(mode === 'employee' ? 'Employee default' : String(all.data?.find(item => String(item.id) === task)?.name ?? 'Task'))],
          ['effective_date','Effective date', row => dateText(row.effective_date)],['rate','Hourly rate', row => row.rate == null ? '—' : money(row.rate)],
        ]}/>
      </Waiting>}
    </Panel>
    {edit && <TaskEditor task={edit === true ? undefined : edit} close={() => setEdit(undefined)}/>}
  </>
}
