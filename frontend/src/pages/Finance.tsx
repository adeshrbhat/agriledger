import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useSearchParams } from 'react-router-dom'
import { Area, AreaChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { CatalogForm, DateField, NumberField, Picker, PlantationFields, TextField, BusinessTable, currency, dated, formValues, options } from '../components/business'
import { Dialog, ErrorNotice, Field, Heading, Pager, Panel, Submit, Table, Waiting, type Column } from '../components/ui'
import { useData, useFarm, useSave } from '../hooks/data'
import { api, download, query, type Row } from '../services/api'
import { dateText, money } from '../utils/format'
import ExpenseNote from './ExpenseNote'

const base='/business'
const kinds=['INCOME','EXPENSE','CREDIT_INCOME','CREDIT_EXPENSE','COLLECT','SETTLE','TRANSFER','OPENING','CAPITAL','WITHDRAWAL','LOAN_RECEIPT','LOAN_REPAYMENT','ASSET_PURCHASE']
const methods=['CASH','UPI','BANK_TRANSFER','CHEQUE','CARD','OTHER']
type Overview = { income:number; expenses:number; cogs:number; profit:number; cash:number; bank:number; receivable:number; payable:number; loans:number; trend:Row[] }

export default function Finance() {
  const { t }=useTranslation()
  const [params]=useSearchParams()
  const farm=useFarm()
  const [tab,setTab]=useState(params.has('entry')?'Entry':'Financial overview')
  const [from,setFrom]=useState('')
  const [to,setTo]=useState('')
  const today=farm.data?.today
  const overview=useData<Overview>(query(base+'/overview',{from,to}),tab==='Financial overview')
  return <>
    <Heading title="Finance" actions={<>
      <button type="button" className="button primary" onClick={() => setTab('Entry')}>{t('Add transaction')}</button>
      <Link to="/statements" className="button secondary">{t('Statements & Downloads')}</Link>
    </>}/>
    <div className="tabs">{['Financial overview','Entry','Type an expense','Transactions','Accounts','Invoices','Budgets'].map(label=>
      <button type="button" key={label} className={tab===label?'selected':''} onClick={()=>setTab(label)}>{t(label)}</button>)}</div>
    {tab==='Financial overview' && <>
      <Panel title="Reporting period">
        <div className="filters">
          <Field label="From"><input type="date" value={from || (today ? today.slice(0,7)+'-01':'')} max={to||today} onChange={event=>setFrom(event.target.value)}/></Field>
          <Field label="To"><input type="date" value={to||today||''} min={from||undefined} max={today} onChange={event=>setTo(event.target.value)}/></Field>
        </div>
      </Panel>
      <Waiting loading={overview.isPending} error={overview.error}>{overview.data && <>
        <div className="metrics">{([
          ['Operating income',overview.data.income],['Operating expenses',overview.data.expenses+overview.data.cogs],
          ['Net profit',overview.data.profit],['Cash balance',overview.data.cash],['Bank balance',overview.data.bank],
          ['Receivables',overview.data.receivable],['Supplier payables',overview.data.payable],['Outstanding loans',overview.data.loans],
        ] as const).map(([title,value])=><div className="metric" key={title}><h2>{t(title)}</h2><strong>{money(value)}</strong></div>)}</div>
        {overview.data.trend.length>0 && <Panel title="Monthly income and expenses"><div className="chart">
          <ResponsiveContainer width="100%" height="100%"><AreaChart data={overview.data.trend}>
            <CartesianGrid vertical={false} stroke="var(--line)"/><XAxis dataKey="month" tickFormatter={dateText}/><YAxis width={65}/>
            <Tooltip labelFormatter={dateText} formatter={(value,name)=>[money(value),t(String(name))]}/>
            <Area name="Income" dataKey="income" type="monotone" stroke="var(--chart-green)" fill="var(--chart-fill)" isAnimationActive={false}/>
            <Area name="Expenses" dataKey="expenses" type="monotone" stroke="#a66c39" fill="transparent" isAnimationActive={false}/>
          </AreaChart></ResponsiveContainer></div></Panel>}
      </>}</Waiting>
    </>}
    {tab==='Entry' && <TransactionEntry today={today} initial={params.get('entry') ?? undefined}/>}
    {tab==='Type an expense' && <ExpenseNote today={today}/>}
    {tab==='Transactions' && <JournalList today={today}/>}
    {tab==='Accounts' && <><Panel title="Add an account">
      <CatalogForm endpoint={base+'/accounts'}><TextField label="Account name" name="name" required/>
        <Picker label="Type" name="kind" required rows={options(['CASH','BANK','INCOME','EXPENSE','LOAN','ASSET'])}/>
        <TextField label="Last four bank account digits" name="lastDigits" limit={4}/></CatalogForm>
    </Panel><Panel title="Chart of accounts"><BusinessTable endpoint={base+'/accounts'}
      columns={[[ 'name','Account'],['kind','Type',row=>t(String(row.kind))],['masked_number','Account number'],currency('balance','Current balance')]}/></Panel></>}
    {tab==='Invoices' && <Panel title="Buyer and supplier invoices"><BusinessTable endpoint={base+'/invoices'} columns={[
      ['id','Invoice'],dated('posted_on'),['contact','Contact'],['kind','Type',row=>t(String(row.kind))],['reference','Reference'],
      dated('due_on','Due date'),currency('amount','Amount'),currency('outstanding','Outstanding'),
    ]}/><button type="button" className="button primary" onClick={()=>setTab('Entry')}>{t('Record settlement')}</button></Panel>}
    {tab==='Budgets' && <Budgets today={today}/>}
  </>
}

function TransactionEntry({today,initial}: {today?:string;initial?:string}) {
  const {t}=useTranslation()
  const [kind,setKind]=useState(kinds.includes(initial??'')?initial!:'EXPENSE')
  const [key,setKey]=useState(()=>crypto.randomUUID())
  const [last,setLast]=useState<Row>()
  const accounts=useData<Row[]>(base+'/accounts')
  const contacts=useData<Row[]>(base+'/contacts')
  const plantations=useData<Row[]>(base+'/plantations')
  const blocks=useData<Row[]>(base+'/blocks')
  const settling=kind==='COLLECT'||kind==='SETTLE'
  const invoiced=kind.startsWith('CREDIT_')
  const invoices=useData<Row[]>(base+'/invoices',settling)
  const save=useSave((data:FormData)=>{
    const {plantationId,blockId,...entry}=formValues(data)
    return api<Row>(base+'/transactions','POST',{...entry,kind,scope:{plantationId,blockId},requestKey:key})
  },row=>{setLast(row);setKey(crypto.randomUUID())})
  const cash=(accounts.data??[]).filter(row=>row.kind==='BANK'||row.kind==='CASH')
  const otherKind=kind.includes('INCOME')?'INCOME':kind.includes('EXPENSE')?'EXPENSE':kind.startsWith('LOAN')?'LOAN':kind==='ASSET_PURCHASE'?'ASSET':''
  const parties=(contacts.data??[]).filter(row=>!invoiced||row.kind==='BOTH'||row.kind===(kind==='CREDIT_INCOME'?'BUYER':'SUPPLIER'))
  const unpaid=(invoices.data??[]).filter(row=>Number(row.outstanding)>0 &&
      (kind==='COLLECT'?['CREDIT_INCOME','CREDIT_SALE']:['CREDIT_EXPENSE','CREDIT_PURCHASE']).includes(String(row.kind)))
    .map(row=>({...row,name:'#'+row.id+' · '+row.contact+' · '+money(row.outstanding)}))
  return <Panel title="Record a financial transaction">
    <ErrorNotice error={accounts.error??contacts.error??plantations.error??blocks.error??invoices.error}/>
    <form onSubmit={event=>{event.preventDefault();save.mutate(new FormData(event.currentTarget))}}>
      <div className="form-grid">
        <Picker label="Transaction type" name="kind" rows={options(kinds)} required value={kind} change={setKind}/>
        <DateField label="Date" name="date" value={today} max={today}/>
        <NumberField label={kind==='LOAN_REPAYMENT'?'Principal amount':'Amount'} name="amount" min="0.01"/>
        {!invoiced && <Picker label={kind==='TRANSFER'?'From account':'Cash or bank account'} name="accountId" rows={cash} required/>}
        {kind==='TRANSFER' && <Picker label="To account" name="otherAccountId" rows={cash} required/>}
        {otherKind && <Picker label={otherKind==='LOAN'?'Loan account':otherKind==='ASSET'?'Asset account':'Category'} name="otherAccountId"
          rows={(accounts.data??[]).filter(row=>row.kind===otherKind)} required/>}
        {settling && <Picker label="Invoice" name="documentId" rows={unpaid} required/>}
        {!settling && <Picker label="Buyer or supplier" name="contactId" rows={parties} required={invoiced} empty="None"/>}
        {invoiced && <DateField label="Due date" name="dueDate" required={false}/>}
        {kind==='LOAN_REPAYMENT' && <NumberField label="Interest" name="interest" required={false}/>}
        {!invoiced && <Picker label="Payment method" name="paymentMethod" rows={options(methods)} empty="None"/>}
        {!settling&&<PlantationFields plantations={plantations.data??[]} blocks={blocks.data??[]}/>}
        <TextField label="Reference" name="reference"/>
        <TextField label="Description" name="description" limit={500}/>
      </div>
      <ErrorNotice error={save.error}/>
      {last && <p role="status">{t('Posted journal')} #{last.id}</p>}
      <Submit busy={save.isPending}>Post transaction</Submit>
    </form>
    {last&&<JournalDocuments id={Number(last.id)}/>}
  </Panel>
}

function JournalList({today}: {today?:string}) {
  const {t}=useTranslation()
  const [page,setPage]=useState(0)
  const [selected,setSelected]=useState<Row>()
  const [documents,setDocuments]=useState<Row>()
  const [key,setKey]=useState('')
  const data=useData<Row[]>(query(base+'/transactions',{page}))
  const columns:Column[]=[['id','Journal'],dated('posted_on'),['kind','Type',row=>t(String(row.kind))],['description','Description'],
    currency('debit','Debits'),currency('credit','Credits'),['action','',row=><div className="actions">
      <button className="text-link" type="button" onClick={()=>setDocuments(row)}>{t('Documents')}</button>
      {!row.reversed&&!row.reverses_id&&!row.inventory_linked&&!row.source_linked &&
        <button className="text-link" type="button" onClick={()=>{setSelected(row);setKey(crypto.randomUUID())}}>{t('Reverse')}</button>}
    </div>]]
  return <Panel title="Financial journal">
    <Waiting loading={data.isPending} error={data.error}><Table rows={data.data??[]} columns={columns}/></Waiting>
    <Pager page={page} count={data.data?.length??0} change={setPage}/>
    {documents&&<Dialog title="Journal documents" close={()=>setDocuments(undefined)}><JournalDocuments id={Number(documents.id)}/></Dialog>}
    {selected&&<Dialog title="Reverse transaction" close={()=>setSelected(undefined)}>
      <CatalogForm endpoint={base+'/transactions/'+selected.id+'/reverse'} close={()=>setSelected(undefined)} values={form=>({...formValues(form),requestKey:key})}>
        <DateField label="Date" name="date" value={today} max={today}/><TextField label="Reason" name="reason" limit={500} required/>
      </CatalogForm></Dialog>}
  </Panel>
}

function JournalDocuments({id}: {id:number}) {
  const {t}=useTranslation()
  const [exportError,setExportError]=useState<unknown>()
  const path=base+'/transactions/'+id+'/attachments'
  const files=useData<Row[]>(path)
  const save=useSave((form:FormData)=>api(path,'POST',form))
  return <div>
    <form onSubmit={event=>{event.preventDefault();const form=event.currentTarget;save.mutate(new FormData(form),{onSuccess:()=>form.reset()})}}>
      <Field label="Receipt or invoice document"><input type="file" name="file" required accept="application/pdf,image/jpeg,image/png"/></Field>
      <Submit busy={save.isPending}>Upload document</Submit>
    </form>
    <ErrorNotice error={save.error??exportError}/>
    <Waiting loading={files.isPending} error={files.error}><Table rows={files.data??[]} columns={[
      ['filename','Document',row=><button type="button" className="text-link" aria-label={t('Download')+' '+row.filename}
        onClick={()=>{setExportError(null);void download(path+'/'+row.id,String(row.filename)).catch(setExportError)}}>{row.filename}</button>],
    ]}/></Waiting>
  </div>
}

function Budgets({today}: {today?:string}) {
  const {t}=useTranslation()
  const accounts=useData<Row[]>(base+'/accounts')
  const plantations=useData<Row[]>(base+'/plantations')
  return <>
    <Panel title="Add budget"><CatalogForm endpoint={base+'/budgets'}>
      <TextField label="Budget name" name="name" required/>
      <DateField label="From" name="from" value={today}/>
      <DateField label="To" name="to" value={today}/>
      <NumberField label="Budget amount" name="amount" min="0.01"/>
      <Picker label="Plantation" name="plantationId" rows={plantations.data??[]} empty="All plantations"/>
      <Picker label="Category" name="accountId" rows={(accounts.data??[]).filter(a=>['EXPENSE','COGS'].includes(String(a.kind)))} empty="All categories"/>
      <NumberField label="Warning percent" name="threshold" step="1" min="1" value="80"/>
    </CatalogForm></Panel>
    <Panel title="Budget versus actual"><BusinessTable endpoint={base+'/budgets'} columns={[
      ['name','Budget'],dated('from_date','From'),dated('to_date','To'),currency('amount','Allocated'),currency('actual','Actual'),
      ['remaining','Remaining balance',row=>money(Number(row.amount)-Number(row.actual))],
      ['warning','Status',row=>Number(row.actual)*100>=Number(row.amount)*Number(row.threshold)?t('Budget threshold reached'):'—'],
    ]}/></Panel>
  </>
}
