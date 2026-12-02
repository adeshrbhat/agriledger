import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import { BusinessTable, CatalogForm, NumberField, Picker, TextField, options } from '../components/business'
import { Dialog, ErrorNotice, Heading, Panel, Table, Waiting } from '../components/ui'
import { useData, useSave } from '../hooks/data'
import { api, type Row } from '../services/api'
import { Equipment, FieldRecords } from './FarmRegisters'

export default function Plantations() {
  const {t}=useTranslation()
  const [tab,setTab]=useState('Plantations')
  const [edit,setEdit]=useState<Row>()
  const data=useData<Row[]>('/business/plantations')
  const status=useSave((row:Row)=>api('/business/plantations/'+row.id+'/status','PATCH',{active:!row.active}))
  return <>
    <Heading title="Plantation operations" actions={<>
      <Link className="button primary" to="/inventory?entry=HARVEST">{t('Record harvest')}</Link>
      <Link className="button secondary" to="/inventory?entry=SALE">{t('Record sale')}</Link>
    </>}/>
    <div className="tabs">{['Plantations','Blocks','Buyers and suppliers','Equipment','Field records'].map(label=>
      <button type="button" key={label} onClick={()=>setTab(label)} className={tab===label?'selected':''}>{t(label)}</button>)}</div>
    {tab==='Plantations'&&<>
      <Panel title="Register plantation"><PlantationForm/></Panel>
      <Panel title="Plantations">
        <ErrorNotice error={status.error}/>
        <Waiting loading={data.isPending} error={data.error}><Table rows={data.data??[]} columns={[
          ['name','Plantation'],['location','Location'],['survey_number','Survey number'],['area','Land area'],['unit','Unit',row=>t(String(row.unit))],
          ['active','Status',row=>t(row.active?'Active':'Inactive')],['edit','',row=><div className="actions">
            <button className="text-link" type="button" onClick={()=>setEdit(row)}>{t('Edit')}</button>
            <button className="text-link" type="button" disabled={status.isPending} onClick={()=>status.mutate(row)}>{t(row.active?'Deactivate':'Activate')}</button>
          </div>],
        ]}/></Waiting>
      </Panel>
    </>}
    {tab==='Blocks'&&<>
      <Panel title="Add plantation block"><CatalogForm endpoint="/business/blocks">
        <Picker label="Plantation" name="plantationId" required rows={(data.data??[]).filter(row=>row.active)}/>
        <TextField name="name" label="Block name" required/><TextField name="crop" label="Crop or variety" required limit={100}/>
        <NumberField name="area" label="Area in plantation units" min="0.001" step="0.001"/>
        <NumberField name="trees" label="Total trees" value="0" step="1"/>
        <NumberField name="productiveTrees" label="Productive trees" value="0" step="1"/>
      </CatalogForm></Panel>
      <Panel title="Blocks"><BusinessTable endpoint="/business/blocks" columns={[[ 'plantation','Plantation'],['name','Block'],
        ['crop','Crop or variety'],['area','Land area'],['unit','Unit',row=>t(String(row.unit))],['trees','Total trees'],['productive_trees','Productive trees']]}/></Panel>
    </>}
    {tab==='Buyers and suppliers'&&<>
      <Panel title="Add buyer or supplier"><CatalogForm endpoint="/business/contacts">
        <TextField name="name" label="Name" required/>
        <Picker label="Type" name="kind" rows={options(['BUYER','SUPPLIER','BOTH'])} required/>
        <TextField name="phone" label="Phone" limit={24}/><TextField name="notes" label="Notes" limit={500}/>
      </CatalogForm></Panel>
      <Panel title="Buyers and suppliers"><BusinessTable endpoint="/business/contacts" columns={[[ 'name','Name'],
        ['kind','Type',row=>t(String(row.kind))],['phone','Phone'],['notes','Notes']]}/></Panel>
    </>}
    {tab==='Equipment'&&<Equipment/>}
    {tab==='Field records'&&<FieldRecords/>}
    {edit&&<Dialog title="Edit plantation" close={()=>setEdit(undefined)}><PlantationForm row={edit} close={()=>setEdit(undefined)}/></Dialog>}
  </>
}

function PlantationForm({row,close}: {row?:Row;close?:()=>void}) {
  return <CatalogForm endpoint={'/business/plantations'+(row?'/'+row.id:'')} method={row?'PUT':'POST'} close={close}>
    <TextField name="name" label="Plantation name" required value={String(row?.name??'')}/>
    <TextField name="location" label="Location" limit={220} value={String(row?.location??'')}/>
    <TextField name="surveyNumber" label="Survey number" limit={80} value={String(row?.survey_number??'')}/>
    <NumberField name="area" label="Land area" step="0.001" min="0.001" value={String(row?.area??'')}/>
    <FieldUnit initial={String(row?.unit??'')}/>
    <TextField name="notes" label="Notes" limit={500} value={String(row?.notes??'')}/>
  </CatalogForm>
}

function FieldUnit({initial}: {initial:string}) {
  const [unit,setUnit]=useState(initial)
  return <Picker label="Unit" name="unit" required rows={options(['ACRE','GUNTA','HECTARE','SQ_FT'])} value={unit} change={setUnit}/>
}
