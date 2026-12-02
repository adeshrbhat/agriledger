import { Download, Printer } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { DateField, Picker, PlantationFields, formValues, options } from '../components/business'
import { ErrorNotice, Heading, Panel, Table, type Column } from '../components/ui'
import { useData, useFarm, useWorkers } from '../hooks/data'
import { api, download, exportBlob, type Row } from '../services/api'
import { dateText, money } from '../utils/format'
import { dates, presets, type Preset } from '../utils/periods'

const sectionNames = {
  FINANCE:'Financial statement', INCOME:'Income only', EXPENSES:'Expenses only', CASH_BANK:'Cash and bank statement', CASH_FLOW:'Cash flow',
  PROFIT_LOSS:'Profit and loss', TRIAL_BALANCE:'Trial balance', BALANCE_SHEET:'Balance sheet',
  LABOUR:'Complete labour statement', ATTENDANCE:'Worker attendance', WAGES:'Worker wages', WAGE_PAYMENTS:'Worker payments', PAYROLL:'Approved payroll',
  ADVANCES:'Worker advances', INVENTORY:'Stock and movements', PURCHASES:'Stock purchases', CONSUMPTION:'Stock consumption',
  HARVEST:'Harvest', PROCESSING:'Processing', SALES:'Sales', BUYERS:'Buyer receivables', SUPPLIERS:'Supplier payables',
  LOANS:'Loan activity', CAPITAL:'Owner equity', EQUIPMENT:'Equipment acquisition and service', FIELD_RECORDS:'Field and market records', BUDGETS:'Budget utilization',
}
type Module=keyof typeof sectionNames
type Section={title:string;columns:string[];rows:(string|number|boolean|null)[][];count:number}
type Book={reference:string;organization:string;currency:string;from:string;to:string;generatedAt:string;accountingBasis:string;filters:Record<string,string>;sections:Section[]}
const formats=['PDF','XLSX','DOCX','CSV','HTML','ZIP']
const base='/business/statements'

export default function Statements() {
  const {t,i18n}=useTranslation()
  const farm=useFarm()
  const workers=useWorkers()
  const [preset,setPreset]=useState<Preset>('This month')
  const [modules,setModules]=useState<Module[]>(['FINANCE'])
  const [book,setBook]=useState<Book>()
  const [format,setFormat]=useState('PDF')
  const [error,setError]=useState<unknown>()
  const [busy,setBusy]=useState(false)
  const [exporting,setExporting]=useState(false)
  const [reset,setReset]=useState(0)
  const today=farm.data?.today
  const range=today?dates(preset,today):undefined
  async function preview(form:HTMLFormElement) {
    setBusy(true);setError(null);setBook(undefined)
    try {
      const {period,...filters}=formValues(new FormData(form))
      setBook(await api<Book>(base+'/preview','POST',{
        ...filters,modules,language:i18n.language==='kn'?'kn':'en',
      }))
    } catch(failure){setError(failure)}
    finally{setBusy(false)}
  }
  async function getExport(print:boolean) {
    if(!book)return
    setExporting(true);setError(null)
    const path=base+'/'+book.reference+'/'+(print?'HTML':format)
    try {
      if(!print){await download(path,'AgriLedger_Statement_'+book.from+'_'+book.to+'.'+format.toLowerCase());return}
      const url=URL.createObjectURL(await exportBlob(path))
      const frame=document.createElement('iframe')
      frame.title=t('Printable statement')
      frame.style.cssText='position:fixed;width:1px;height:1px;opacity:0;pointer-events:none'
      frame.onload=()=>{
        frame.contentWindow?.addEventListener('afterprint',()=>{frame.remove();URL.revokeObjectURL(url)},{once:true})
        frame.contentWindow?.print()
      }
      frame.src=url
      document.body.append(frame)
      setTimeout(()=>{frame.remove();URL.revokeObjectURL(url)},120_000)
    }catch(failure){setError(failure)}
    finally{setExporting(false)}
  }
  return <>
    <Heading title="Statements & Downloads"/>
    <Panel title="Statement filters">
      <ErrorNotice error={farm.error??workers.error}/>
      <form key={reset} onChange={()=>setBook(undefined)} onSubmit={event=>{event.preventDefault();void preview(event.currentTarget)}}>
        <fieldset disabled={busy}>
          <div className="form-grid">
            <Picker label="Date range" name="period" rows={options([...presets])} value={preset} change={value=>setPreset(value as Preset)} required/>
            <DateField label="From" name="from" value={range?.from} max={today}/>
            <DateField label="To" name="to" value={range?.to} max={today}/>
          </div>
          <fieldset className="statement-sections"><legend>{t('Statement sections')}</legend>
            <div className="actions">
              <button type="button" className="button secondary" onClick={()=>{setBook(undefined);setModules(['FINANCE','CASH_BANK','LABOUR','INVENTORY','HARVEST','PROCESSING','SALES','BUYERS','SUPPLIERS','LOANS','EQUIPMENT','FIELD_RECORDS','BUDGETS'])}}>{t('Select combined statement')}</button>
              <button type="button" className="button secondary" onClick={()=>{setBook(undefined);setModules([])}}>{t('Clear sections')}</button>
            </div>
            <div className="form-grid">
              {(Object.entries(sectionNames) as [Module,string][]).map(([key,name])=><label className="check" key={key}>
                <input type="checkbox" checked={modules.includes(key)} onChange={event=>setModules(
                  event.target.checked?[...modules,key]:modules.filter(module=>module!==key),
                )}/>{t(name)}</label>)}
            </div>
          </fieldset>
          <StatementFilters workers={workers.data??[]}/>
        </fieldset>
        <div className="actions">
          <button type="submit" className="button primary" disabled={!modules.length||!today||busy}>{t(busy?'Loading…':'Preview statement')}</button>
          <button type="button" className="button secondary" disabled={busy} onClick={()=>{
            setReset(reset+1);setBook(undefined);setError(null);setPreset('This month');setModules(['FINANCE'])
          }}>{t('Clear filters')}</button>
        </div>
      </form>
    </Panel>
    <ErrorNotice error={error}/>
    {book&&<Panel title="Statement preview" actions={<div className="actions">
      <Picker label="Export format" name="format" rows={options(formats)} value={format} change={setFormat}/>
      <button type="button" className="button primary" disabled={exporting} onClick={()=>void getExport(false)}><Download size={17}/>{t(exporting?'Downloading…':'Download statement')}</button>
      <button type="button" className="button secondary" disabled={exporting} onClick={()=>void getExport(true)}><Printer size={17}/>{t('Print statement')}</button>
    </div>}>
      <p><strong>{book.organization}</strong> · {dateText(book.from)} – {dateText(book.to)} · {book.currency}</p>
      <p>{t(book.accountingBasis)}</p>
      {Object.entries(book.filters).map(([name,value])=><p key={name}>{t(name)} · {value}</p>)}
      {book.sections.map((section,index)=><section className="statement-section" key={section.title+index}>
        <h3>{t(section.title)}</h3>
        <p>{section.count} {t('rows')}</p>
        <Table columns={section.columns.map((label,index)=>[String(index),label,row=>display(row[index],label)] as Column)}
          rows={section.rows.map(row=>Object.fromEntries(row.map((value,index)=>[String(index),value])))}/>
        {section.count>section.rows.length&&<p>{t('The preview shows the first 50 rows. Downloads include the whole selection.')}</p>}
      </section>)}
    </Panel>}
  </>
}

function display(value:Row[string],label:string) {
  if(value==null)return '—'
  if(label==='Date'&&typeof value==='string')return dateText(value)
  if(typeof value==='boolean')return value?'Yes':'No'
  if(typeof value==='number'&&label!=='Measured value'&&/amount|debit|credit|cash|profit|expense|income|balance|value|money|movement|wages|net paid|adjustments|cost|assets|liabilities|equity|earnings|advance|withdrawal|deposit|budget/i.test(label))
    return money(value)
  return value
}

function StatementFilters({workers}: {workers:Row[]}) {
  const {t}=useTranslation()
  const plantations=useData<Row[]>('/business/plantations')
  const blocks=useData<Row[]>('/business/blocks')
  const accounts=useData<Row[]>('/business/accounts')
  const items=useData<Row[]>('/business/inventory/items')
  const warehouses=useData<Row[]>('/business/inventory/warehouses')
  const contacts=useData<Row[]>('/business/contacts')
  return <details><summary>{t('Advanced filters')}</summary>
    <ErrorNotice error={plantations.error??blocks.error??accounts.error??items.error??warehouses.error??contacts.error}/>
    <div className="form-grid">
      <PlantationFields plantations={plantations.data??[]} blocks={blocks.data??[]}/>
      <Picker label="Account" name="accountId" rows={accounts.data??[]} empty="All"/>
      <Picker label="Employee" name="employeeId" rows={workers} empty="All employees"/>
      <Picker label="Item" name="itemId" rows={items.data??[]} empty="All"/>
      <Picker label="Warehouse" name="warehouseId" rows={warehouses.data??[]} empty="All"/>
      <Picker label="Buyer or supplier" name="contactId" rows={contacts.data??[]} empty="All"/>
    </div></details>
}
