import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useSearchParams } from 'react-router-dom'
import { BusinessTable, CatalogForm, DateField, NumberField, Picker, PlantationFields, TextField, currency, dated, formValues, options } from '../components/business'
import { Dialog, ErrorNotice, Field, Heading, Pager, Panel, Submit, Table, Waiting } from '../components/ui'
import { useData, useFarm, useSave } from '../hooks/data'
import { api, query, type Row } from '../services/api'
import { money } from '../utils/format'

const base='/business/inventory'
const kinds=['OPENING','PURCHASE','CONSUME','TRANSFER','HARVEST','PROCESS','SALE','LOSS']
const methodOptions=options(['CASH','UPI','BANK_TRANSFER','CHEQUE','CARD','OTHER'])

export default function Inventory() {
  const {t}=useTranslation()
  const [params]=useSearchParams()
  const farm=useFarm()
  const plantations=useData<Row[]>('/business/plantations')
  const [tab,setTab]=useState(params.has('entry')?'Stock entry':'Current stock')
  const totals=useData<Row>('/business/overview',tab==='Current stock')
  return <>
    <Heading title="Inventory" actions={<>
      <button className="button primary" type="button" onClick={()=>setTab('Stock entry')}>{t('Record stock movement')}</button>
      <Link to="/statements" className="button secondary">{t('Statements & Downloads')}</Link>
    </>}/>
    <div className="tabs">{['Current stock','Stock entry','Stock history','Items','Warehouses'].map(label=>
      <button type="button" key={label} className={tab===label?'selected':''} onClick={()=>setTab(label)}>{t(label)}</button>)}</div>
    {tab==='Current stock' && <>
      <Waiting loading={totals.isPending} error={totals.error}>{totals.data&&<div className="metrics">
        {([['Inventory items',totals.data.items],['Low stock',totals.data.low_stock],
          ['Out of stock',totals.data.out_of_stock],['Inventory value',money(totals.data.stock_value)]] as const)
          .map(([title,value])=><div className="metric" key={title}><h2>{t(title)}</h2><strong>{value}</strong></div>)}
      </div>}</Waiting>
      <Panel title="Current stock by warehouse"><BusinessTable endpoint={base+'/balances'} columns={[
        ['item','Item'],['warehouse','Warehouse'],['quantity','Quantity'],['unit','Unit'],currency('value','Value'),
      ]}/></Panel>
    </>}
    {tab==='Stock entry' && <StockEntry today={farm.data?.today} initial={params.get('entry')??undefined}/>}
    {tab==='Stock history' && <StockHistory today={farm.data?.today}/>}
    {tab==='Items' && <>
      <Panel title="Register an inventory item"><CatalogForm endpoint={base+'/items'}>
        <TextField label="Item name" name="name" required/><TextField label="Item code" name="sku" required limit={60}/>
        <TextField label="Category" name="category" required limit={80}/>
        <Picker label="Type" name="kind" rows={options(['INPUT','CONSUMABLE','RAW','FINISHED'])} required/>
        <TextField label="Base unit" name="unit" required limit={30}/>
        <NumberField label="Reorder level" name="reorderLevel" step="0.001" value="0"/>
      </CatalogForm></Panel>
      <Panel title="Inventory items"><BusinessTable endpoint={base+'/items'} columns={[
        ['name','Item'],['sku','Item code'],['category','Category'],['kind','Type',row=>t(String(row.kind))],['quantity','Quantity'],
        ['reorder_level','Reorder level'],['unit','Unit'],currency('value','Value'),
      ]}/></Panel>
    </>}
    {tab==='Warehouses' && <>
      <Panel title="Add warehouse"><CatalogForm endpoint={base+'/warehouses'}><TextField label="Warehouse name" name="name" required/>
        <Picker label="Plantation" name="plantationId" rows={plantations.data??[]} empty="Unallocated"/>
      </CatalogForm></Panel>
      <Panel title="Warehouses"><BusinessTable endpoint={base+'/warehouses'} columns={[[ 'name','Warehouse'],['plantation','Plantation']]}/></Panel>
    </>}
  </>
}

function StockEntry({today,initial}: {today?:string;initial?:string}) {
  const {t}=useTranslation()
  const [kind,setKind]=useState(kinds.includes(initial??'')?initial!:'PURCHASE')
  const [payment,setPayment]=useState('paid')
  const [key,setKey]=useState(()=>crypto.randomUUID())
  const [posted,setPosted]=useState<Row>()
  const [cashCost,setCashCost]=useState(false)
  const items=useData<Row[]>(base+'/items')
  const warehouses=useData<Row[]>(base+'/warehouses')
  const accounts=useData<Row[]>('/business/accounts')
  const contacts=useData<Row[]>('/business/contacts')
  const plantations=useData<Row[]>('/business/plantations')
  const blocks=useData<Row[]>('/business/blocks')
  const process=kind==='PROCESS'
  const payable=['PURCHASE','SALE'].includes(kind)
  const costing=['HARVEST','PROCESS'].includes(kind)
  const credit=payable&&payment==='credit'
  const save=useSave((data:FormData)=>{
    const {plantationId,blockId,settlement,...entry}=formValues(data)
    return api<Row>(base+'/operations','POST',{...entry,kind,credit,scope:{plantationId,blockId},requestKey:key})
  },row=>{setPosted(row);setKey(crypto.randomUUID())})
  const eligible=(items.data??[]).filter(row=>kind==='HARVEST'||process ? row.kind==='RAW' :
    kind==='SALE'?['RAW','FINISHED'].includes(String(row.kind)):true)
  return <Panel title="Record stock movement">
    <ErrorNotice error={items.error??warehouses.error??accounts.error??contacts.error??plantations.error??blocks.error}/>
    <form onSubmit={event=>{event.preventDefault();save.mutate(new FormData(event.currentTarget))}}>
      <div className="form-grid">
        <Picker label="Movement type" name="kind" rows={options(kinds)} required value={kind}
          change={value=>{setKind(value);setCashCost(false);setPayment('paid')}}/>
        <DateField label="Date" name="date" value={today} max={today}/>
        <Picker label={process?'Raw produce':'Item'} name="itemId" rows={eligible} required/>
        <Picker label={kind==='TRANSFER'||process?'Source warehouse':'Warehouse'} name="warehouseId" rows={warehouses.data??[]} required/>
        <NumberField label={process?'Input quantity':'Quantity'} name="quantity" step="0.001" min="0.001"/>
        {(kind==='TRANSFER'||process)&&<Picker label="Destination warehouse" name="destinationId" rows={warehouses.data??[]}
          empty={process?'Same warehouse':'Select'} required={!process}/>}
        {process&&<><Picker label="Finished produce" name="outputItemId" rows={(items.data??[]).filter(row=>row.kind==='FINISHED')} required/>
          <NumberField label="Output quantity" name="outputQuantity" step="0.001" min="0.001"/></>}
        {(kind==='OPENING'||payable)&&<NumberField label={kind==='SALE'?'Sale proceeds':'Total cost'} name="amount" min={payable?'0.01':'0'}/>}
        {costing&&<Field label="Additional direct cost"><input type="number" name="amount" step="0.01" min="0" inputMode="decimal"
          onChange={event=>setCashCost(Number(event.target.value)>0)}/></Field>}
        {payable&&<Picker label="Settlement" name="settlement" rows={options(['paid','credit'])} required value={payment} change={setPayment}/>}
        {((payable&&!credit)||costing&&cashCost)&&<Picker label="Cash or bank account" name="cashAccountId"
          rows={(accounts.data??[]).filter(row=>row.kind==='BANK'||row.kind==='CASH')} required/>}
        {payable&&<Picker label={kind==='SALE'?'Buyer':'Supplier'} name="contactId"
          rows={(contacts.data??[]).filter(row=>row.kind==='BOTH'||row.kind===(kind==='SALE'?'BUYER':'SUPPLIER'))} required={credit} empty="None"/>}
        {payable&&!credit&&<Picker label="Payment method" name="paymentMethod" rows={methodOptions} empty="None"/>}
        {credit&&<DateField label="Due date" name="dueDate" required={false}/>}
        <PlantationFields plantations={plantations.data??[]} blocks={blocks.data??[]}/>
        <TextField label="Batch" name="batch" limit={80}/>
        {['OPENING','PURCHASE','HARVEST','PROCESS'].includes(kind)&&<DateField label="Expiry date" name="expiresOn" required={false}/>}
        <TextField label="Reference" name="reference"/><TextField label="Description" name="description" limit={500}/>
      </div>
      {kind==='HARVEST'&&<p>{t('Select the plantation where the produce was harvested.')}</p>}
      {posted&&<p role="status">{t('Recorded stock operation')} #{posted.id}{posted.journal_id&&' · '+t('Journal')+' #'+posted.journal_id}</p>}
      <ErrorNotice error={save.error}/><Submit busy={save.isPending}>Save stock movement</Submit>
    </form>
  </Panel>
}

function StockHistory({today}: {today?:string}) {
  const {t}=useTranslation()
  const [page,setPage]=useState(0)
  const [edit,setEdit]=useState<{row:Row;key:string}>()
  const data=useData<Row[]>(query(base+'/operations',{page}))
  return <Panel title="Stock history">
    <Waiting loading={data.isPending} error={data.error}><Table rows={data.data??[]} columns={[
      ['id','Operation'],dated('posted_on'),['kind','Type',row=>t(String(row.kind))],['movements','Stock movements'],['batch','Batch'],
      dated('expires_on','Expiry date'),['journal_id','Journal'],['description','Description'],['action','',row=>!row.reversed&&!row.reverses_id&&
        <button type="button" className="text-link" onClick={()=>setEdit({row,key:crypto.randomUUID()})}>{t('Reverse')}</button>],
    ]}/></Waiting>
    <Pager page={page} count={data.data?.length??0} change={setPage}/>
    {edit&&<Dialog title="Reverse stock movement" close={()=>setEdit(undefined)}><CatalogForm
      endpoint={base+'/operations/'+edit.row.id+'/reverse'} close={()=>setEdit(undefined)}
      values={form=>({...formValues(form),requestKey:edit.key})}>
      <DateField label="Date" name="date" value={today} max={today}/><TextField label="Reason" name="reason" required limit={500}/>
    </CatalogForm></Dialog>}
  </Panel>
}
