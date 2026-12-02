import { useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { ErrorNotice, Field, Submit, Table, Waiting, type Column } from './ui'
import { useData, useSave } from '../hooks/data'
import { api, type Row } from '../services/api'
import { dateText, money } from '../utils/format'

export const currency = (key: string, label: string): Column => [key,label,row => money(row[key])]
export const dated = (key: string, label = 'Date'): Column => [key,label,row => row[key] ? dateText(row[key]) : '—']
export const formValues = (form: FormData) => Object.fromEntries(
  [...form.entries()].map(([key,value]) => [key,value === '' ? null : value]),
)
export const options = (values: string[]): Row[] => values.map(value => ({ id: value,name: value }))

export function Picker({ label, name, rows, required, value, change, empty = 'Select', labelKey = 'name' }: {
  label: string; name: string; rows: Row[]; required?: boolean; value?: string; change?: (value: string) => void; empty?: string; labelKey?: string
}) {
  const { t } = useTranslation()
  return <Field label={label}><select name={name} required={required} value={value} onChange={change ? event => change(event.target.value) : undefined}>
    <option value="">{t(empty)}</option>
    {rows.map(row => <option value={String(row.id)} key={String(row.id)}>{t(String(row[labelKey]))}</option>)}
  </select></Field>
}

export function TextField({ label, name, limit = 120, required = false, value }: {
  label: string; name: string; limit?: number; required?: boolean; value?: string
}) {
  return <Field label={label}><input name={name} maxLength={limit} required={required} defaultValue={value}/></Field>
}

export function NumberField({ label, name, step = '0.01', min = '0', required = true, value }: {
  label: string; name: string; step?: string; min?: string; required?: boolean; value?: string
}) {
  return <Field label={label}><input name={name} type="number" step={step} min={min} required={required} inputMode="decimal" defaultValue={value}/></Field>
}

export function DateField({ label, name, value, max, required = true }: {
  label: string; name: string; value?: string; max?: string; required?: boolean
}) {
  return <Field label={label}><input name={name} type="date" required={required} key={value} defaultValue={value} max={max}/></Field>
}

export function CatalogForm({ endpoint, children, method = 'POST', close, values = formValues }: {
  endpoint: string; children: ReactNode; method?: string; close?: () => void; values?: (data: FormData) => unknown
}) {
  const save = useSave((data: FormData) => api(endpoint,method,values(data)),close)
  return <form onSubmit={event => {
    event.preventDefault()
    save.mutate(new FormData(event.currentTarget))
  }}>
    <div className="form-grid">{children}</div>
    <ErrorNotice error={save.error}/><Submit busy={save.isPending}/>
  </form>
}

export function BusinessTable({ endpoint, columns }: { endpoint: string; columns: Column[] }) {
  const data = useData<Row[]>(endpoint)
  return <Waiting loading={data.isPending} error={data.error}><Table rows={data.data ?? []} columns={columns}/></Waiting>
}

export function PlantationFields({ plantations, blocks }: { plantations: Row[]; blocks: Row[] }) {
  const [plantation, setPlantation] = useState('')
  const [block, setBlock] = useState('')
  return <>
    <Picker label="Plantation" name="plantationId" rows={plantations.filter(p => p.active !== false)} value={plantation}
      change={value => { setPlantation(value); setBlock('') }} empty="Unallocated"/>
    {plantation && <Picker label="Block" name="blockId" rows={blocks.filter(row => String(row.plantation_id) === plantation)} value={block}
      change={setBlock} empty="Unallocated"/>}
  </>
}
