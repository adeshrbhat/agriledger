import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { CatalogForm, DateField, NumberField, Picker, PlantationFields, TextField, currency, dated, formValues, options } from '../components/business'
import { ErrorNotice, Field, Panel, Pager, Table, Waiting } from '../components/ui'
import { useData, useFarm } from '../hooks/data'
import { query, type Row } from '../services/api'
import { money } from '../utils/format'

const root='/business'
const observations=['ACTIVITY','IRRIGATION','RAINFALL','CROP_HEALTH','MARKET_PRICE']

export function Equipment() {
  const farm=useFarm()
  const registry=useData<Row[]>(root+'/assets')
  const accounts=useData<Row[]>(root+'/accounts')
  const plantations=useData<Row[]>(root+'/plantations')
  const [asset,setAsset]=useState('')
  const [purchaseCost,setPurchaseCost]=useState(false)
  const [repairCost,setRepairCost]=useState(false)
  const [key,setKey]=useState(()=>crypto.randomUUID())
  const [repairKey,setRepairKey]=useState(()=>crypto.randomUUID())
  const [page,setPage]=useState(0)
  const history=useData<Row[]>(query(root+'/assets/services',{page}))
  const cash=(accounts.data??[]).filter(row=>row.kind==='CASH'||row.kind==='BANK')
  const today=farm.data?.today
  return <>
    <Panel title="Register equipment">
      <ErrorNotice error={accounts.error??plantations.error??farm.error}/>
      <CatalogForm endpoint={root+'/assets'} values={form=>({...formValues(form),requestKey:key})} close={()=>setKey(crypto.randomUUID())}>
        <TextField label="Asset name" name="name" required/>
        <TextField label="Category" name="category" limit={80} required/>
        <TextField label="Serial number" name="serialNumber" limit={100}/>
        <DateField label="Acquired on" name="date" value={today} max={today}/>
        <Picker label="Plantation" name="plantationId" rows={plantations.data??[]} empty="Unallocated"/>
        <Field label="Acquisition cost"><input name="cost" type="number" step="0.01"
          min="0" defaultValue="0" required onChange={event=>setPurchaseCost(Number(event.target.value)>0)}/></Field>
        {purchaseCost&&<><Picker label="Asset account" name="assetAccountId" rows={(accounts.data??[]).filter(row=>row.kind==='ASSET')} required/>
          <Picker label="Cash or bank account" name="cashAccountId" rows={cash} empty="Opening asset balance"/></>}
        <NumberField label="Useful life in months" name="lifespanMonths" min="1" step="1" required={false}/>
        <TextField label="Condition" name="condition" limit={60}/>
      </CatalogForm>
    </Panel>
    <Panel title="Equipment register"><Waiting loading={registry.isPending} error={registry.error}>
      <Table rows={registry.data??[]} columns={[[ 'name','Asset'],['category','Category'],['serial_number','Serial number'],
        ['plantation','Plantation'],dated('acquired_on','Acquired on'),currency('cost','Acquisition cost'),
        ['estimated_book_value','Estimated book value',row=>row.estimated_book_value==null?'—':money(row.estimated_book_value)],
        dated('next_service','Next service'),['condition','Condition']]}/>
    </Waiting></Panel>
    <Panel title="Log equipment service">
      <Picker label="Asset" name="asset" rows={registry.data??[]} value={asset} change={value=>{setAsset(value);setRepairKey(crypto.randomUUID())}}/>
      {asset&&<CatalogForm endpoint={root+'/assets/'+asset+'/services'} values={form=>({...formValues(form),requestKey:repairKey})}
        close={()=>setRepairKey(crypto.randomUUID())}>
        <DateField label="Date" name="date" value={today} max={today}/>
        <DateField label="Next service" name="nextService" required={false}/>
        <TextField label="Description" name="description" limit={500} required/>
        <Field label="Service cost"><input name="cost" type="number" min="0" step="0.01"
          defaultValue="0" required onChange={event=>setRepairCost(Number(event.target.value)>0)}/></Field>
        {repairCost&&<Picker label="Cash or bank account" name="cashAccountId" rows={cash} required/>}
      </CatalogForm>}
    </Panel>
    <Panel title="Service history"><Waiting loading={history.isPending} error={history.error}>
      <Table rows={history.data??[]} columns={[[ 'asset','Asset'],dated('serviced_on'),['description','Description'],
        currency('cost','Service cost'),dated('next_service','Next service'),['journal_id','Journal']]}/>
    </Waiting><Pager page={page} count={history.data?.length??0} change={setPage}/></Panel>
  </>
}

export function FieldRecords() {
  const {t}=useTranslation()
  const farm=useFarm()
  const plantations=useData<Row[]>(root+'/plantations')
  const blocks=useData<Row[]>(root+'/blocks')
  const [kind,setKind]=useState('ACTIVITY')
  const [show,setShow]=useState('')
  const [page,setPage]=useState(0)
  const history=useData<Row[]>(query(root+'/observations',{kind:show,page}))
  const measured=['RAINFALL','MARKET_PRICE'].includes(kind)
  return <>
    <Panel title="Record a field observation">
      <ErrorNotice error={farm.error??plantations.error??blocks.error}/>
      <CatalogForm endpoint={root+'/observations'} values={form=>{
        const {plantationId,blockId,...entry}=formValues(form)
        return {...entry,scope:{plantationId,blockId}}
      }}>
        <Picker label="Type" name="kind" rows={options(observations)} value={kind} change={setKind} required/>
        <DateField label="Date" name="date" value={farm.data?.today} max={farm.data?.today}/>
        <TextField label="Title" name="title" required/>
        <PlantationFields plantations={plantations.data??[]} blocks={blocks.data??[]}/>
        <NumberField label="Measured value" name="measured" step="0.001" required={measured}/>
        <TextField label="Unit" name="unit" limit={40} required={measured}/>
        <TextField label="Source" name="source" limit={160} required={measured}/>
        <TextField label="Notes" name="notes" limit={500}/>
      </CatalogForm>
    </Panel>
    <Panel title="Field records">
      <Picker label="Filter by type" name="kind" rows={options(observations)} empty="All" value={show}
        change={value=>{setShow(value);setPage(0)}}/>
      <Waiting loading={history.isPending} error={history.error}><Table rows={history.data??[]} columns={[
        dated('observed_on'),['kind','Type',row=>t(String(row.kind))],['title','Title'],['plantation','Plantation'],['block','Block'],
        ['measured','Measured value'],['unit','Unit'],['source','Source'],['notes','Notes'],
      ]}/></Waiting>
      <Pager page={page} count={history.data?.length??0} change={setPage}/>
    </Panel>
  </>
}
