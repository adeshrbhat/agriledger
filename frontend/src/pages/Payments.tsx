import { ArrowDownToLine, ReceiptText } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { useSearchParams } from 'react-router-dom'
import { Dialog, ErrorNotice, Field, Heading, Panel, Pager, Submit, Table, Waiting, WorkerSelect } from '../components/ui'
import { Picker } from '../components/business'
import { useData, useFarm, useSave, useWorkers } from '../hooks/data'
import { useOnline } from '../hooks/online'
import { api, query, type Balance, type Row, type Worker } from '../services/api'
import { dateText, money, paise, rupees } from '../utils/format'

const methods = ['CASH','UPI','BANK_TRANSFER']

export default function Payments() {
  const { t } = useTranslation()
  const [params] = useSearchParams()
  const workers = useWorkers()
  const farm = useFarm()
  const [method, setMethod] = useState('')
  const [from, setFrom] = useState('')
  const [to, setTo] = useState('')
  const [page, setPage] = useState(0)
  const [receipt, setReceipt] = useState<Row>()
  const [reversal, setReversal] = useState<Row>()
  const [editing, setEditing] = useState<Row>()
  const history = useData<Row[]>(query('/payments', { method, from, to, page }))
  const paymentStatus = (row: Row) => row.corrected_by ? t('Corrected') : row.reversed ? t('Reversed') : '—'
  return <>
    <Heading title="Payments" subtitle="Record cash, UPI and bank payments against employee balances."/>
    <Panel title="Record payment">
      <ErrorNotice error={workers.error ?? farm.error}/>
      <PaymentForm workers={workers.data ?? []} today={farm.data?.today} initialWorker={params.get('employee') ?? ''} onSaved={setReceipt}/>
    </Panel>
    <Panel title="Payment history">
      <div className="filters">
        <Field label="Method"><select value={method} onChange={event => { setMethod(event.target.value); setPage(0) }}><option value="">{t('All')}</option>
          {methods.map(value => <option key={value} value={value}>{t(value)}</option>)}</select></Field>
        <Field label="From"><input type="date" value={from} onChange={event => { setFrom(event.target.value); setPage(0) }}/></Field>
        <Field label="To"><input type="date" value={to} onChange={event => { setTo(event.target.value); setPage(0) }}/></Field>
      </div>
      <Waiting loading={history.isPending} error={history.error}><Table rows={history.data ?? []} columns={[
        ['employee','Employee'], ['payment_date','Date', row => dateText(row.payment_date)], ['method','Method', row => t(String(row.method))],
        ['payment_type','Type', row => t(String(row.payment_type))],
        ['amount','Amount', row => money(row.amount)], ['advance_amount','Advance', row => row.advance_amount ? money(row.advance_amount) : '—'],
        ['status','Status', paymentStatus], ['receipt','', row => <button className="text-link" onClick={() => setReceipt(row)}><ReceiptText size={16}/>{t('Receipt')}</button>],
        ['actions','', row => row.reversed ? null : <div className="actions">
          <button type="button" className="text-link" onClick={() => setEditing(row)}>{t('Edit payment')}</button>
          <button type="button" className="text-link" onClick={() => setReversal(row)}>{t('Reverse')}</button>
        </div>],
      ]}/><Pager page={page} count={history.data?.length ?? 0} change={setPage}/></Waiting>
    </Panel>
    {receipt && <Dialog title="Receipt" close={() => setReceipt(undefined)}><div className="print-receipt">
      <h3>AgriLedger · {t('Receipt')} #{receipt.id}</h3><dl className="details">
        {([['Employee', receipt.employee], ['Amount', money(receipt.amount)], ['Payment date', dateText(receipt.payment_date)],
          ['Method', t(String(receipt.method))], ['Type', t(String(receipt.payment_type))], ['Reference', receipt.reference || '—'], ['Advance', money(receipt.advance_amount)],
          ['Status', paymentStatus(receipt)]] as const).map(([label,value]) => <div key={label}><dt>{t(label)}</dt><dd>{value}</dd></div>)}
        {receipt.corrects_payment_id != null && <div><dt>{t('Replaces receipt')}</dt><dd>#{receipt.corrects_payment_id}</dd></div>}
        {receipt.corrected_by != null && <div><dt>{t('Replacement receipt')}</dt><dd>#{receipt.corrected_by}</dd></div>}
      </dl></div><button className="button secondary" onClick={() => window.print()}><ArrowDownToLine size={16}/>{t('Print receipt')}</button></Dialog>}
    {editing && <Dialog title="Edit payment" close={() => setEditing(undefined)}>
      <p>{editing.employee} · {t('Receipt')} #{editing.id}</p>
      <PaymentForm original={editing} workers={workers.data ?? []} today={farm.data?.today} onSaved={row => {
        setEditing(undefined)
        setReceipt(row)
      }}/>
    </Dialog>}
    {reversal && <Reverse row={reversal} close={() => setReversal(undefined)}/>}
  </>
}

function PaymentForm({ workers, initialWorker = '', today, original, onSaved }: {
  workers: Worker[]; initialWorker?: string; today?: string; original?: Row; onSaved: (row: Row) => void
}) {
  const { t } = useTranslation()
  const online = useOnline()
  const [worker, setWorker] = useState(original ? String(original.employee_id) : initialWorker)
  const [day, setDay] = useState(original ? String(original.payment_date) : '')
  const [amount, setAmount] = useState(original ? String(original.amount) : '')
  const [approved, setApproved] = useState(0)
  const [key, setKey] = useState(() => crypto.randomUUID())
  const [invalid, setInvalid] = useState('')
  const accounts = useData<Row[]>('/business/accounts')
  const date = day || today || ''
  const path = original ? '/payments/' + original.id : '/payments'
  const balance = useData<Balance>(query(original ? path + '/correction-preview' : '/employees/' + worker + '/balance', { date }), Boolean(worker && date))
  const amountPaise = paise(amount) ?? 0
  const available = Math.round((balance.data?.available ?? 0) * 100)
  const advance = Math.max(0, amountPaise - available)
  const save = useSave((data: FormData) => {
    const payment = {
      employeeId: Number(worker), amount: rupees(amountPaise), date, method: data.get('method'),
      businessAccountId: data.get('businessAccountId') ? Number(data.get('businessAccountId')) : undefined,
      reference: data.get('reference'), notes: data.get('notes'), confirmAdvance: advance > 0 && approved >= advance,
      approvedAdvanceAmount: advance > 0 && approved >= advance ? rupees(approved) : null,
    }
    return original ? api<Row>(path + '/corrections', 'POST', { payment, reason: data.get('reason') }, key)
      : api<Row>(path, 'POST', payment, key)
  }, result => {
    onSaved(result); setApproved(0); setAmount(''); setKey(crypto.randomUUID())
  })
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!online) return
    if (!amountPaise) { setInvalid('Enter a valid amount.'); return }
    setInvalid('')
    if (!balance.data || advance > approved) return
    save.mutate(new FormData(event.currentTarget))
  }
  return <form onSubmit={submit}>
        <div className="form-grid">
          {!original && <WorkerSelect workers={workers} value={worker} change={value => { setWorker(value); setApproved(0) }}/>}
          <Field label="Payment date"><input type="date" required max={today} value={date} onChange={event => { setDay(event.target.value); setApproved(0) }}/></Field>
          <Field label="Amount"><input required inputMode="decimal" value={amount} onChange={event => { setAmount(event.target.value); setApproved(0); setInvalid('') }}/></Field>
          <Field label="Method"><select name="method" defaultValue={String(original?.method ?? methods[0])}>{methods.map(value => <option key={value} value={value}>{t(value)}</option>)}</select></Field>
          <AccountField rows={(accounts.data??[]).filter(row=>row.kind==='CASH'||row.kind==='BANK')} initial={String(original?.business_account_id??'')}/>
          <Field label="Reference"><input name="reference" maxLength={120} defaultValue={String(original?.reference ?? '')}/></Field>
          <Field label="Notes"><input name="notes" maxLength={500} defaultValue={String(original?.notes ?? '')}/></Field>
        </div>
        {original && <Field label="Reason"><textarea name="reason" maxLength={500} required/></Field>}
        {worker && <Waiting loading={balance.isPending} error={balance.error}>{balance.data && <div className="pay-preview">
          {!original && <h3>{workers.find(item => String(item.id) === worker)?.name}</h3>}
          <dl className="details">{[
            ...(original ? [] : [['Wages earned', balance.data.earned], ['Total paid', balance.data.paid]]),
            [original ? 'Balance before replacement' : 'Current balance', balance.data.balance],
            ['Available for this date', balance.data.available], ['Amount', amountPaise / 100],
            ['Remaining balance', (Math.round(balance.data.balance * 100) - amountPaise) / 100],
          ].map(([label,value]) => <div key={label}><dt>{t(String(label))}</dt><dd>{money(value)}</dd></div>)}</dl>
          {advance > 0 && <label className="check warning"><input type="checkbox" checked={approved >= advance}
            onChange={event => setApproved(event.target.checked ? advance : 0)}/>{t('Confirm advance')} · {money(advance / 100)}</label>}
        </div>}</Waiting>}
        <ErrorNotice error={invalid ? new Error(invalid) : save.error??accounts.error}/>
        {save.error && <button type="button" className="text-link" onClick={() => { setApproved(0); void balance.refetch() }}>{t('Refresh balance')}</button>}
        {!online && <p role="status">{t('Connect to record a payment.')}</p>}
        <div className="actions"><button type="submit" className="button primary" disabled={!online || !balance.data || save.isPending || advance > approved}>{t(save.isPending ? 'Saving…' : original ? 'Save correction' : 'Record payment')}</button></div>
      </form>
}

function AccountField({ rows, initial }: {rows:Row[];initial:string}) {
  const [account,setAccount]=useState(initial)
  return <Picker label="Pay from account" name="businessAccountId" rows={rows} empty="Unassigned funding" value={account} change={setAccount}/>
}

function Reverse({ row, close }: { row: Row; close: () => void }) {
  const { t } = useTranslation()
  const save = useSave((reason: FormDataEntryValue | null) => api('/payments/' + row.id + '/reverse', 'POST', { reason }), close)
  return <Dialog title="Reverse payment" close={close}><p>{row.employee} · {money(row.amount)} · {t(String(row.method))}</p>
    <form onSubmit={event => { event.preventDefault(); save.mutate(new FormData(event.currentTarget).get('reason')) }}>
      <Field label="Reason"><textarea name="reason" maxLength={500} required/></Field><ErrorNotice error={save.error}/><Submit busy={save.isPending}>Reverse</Submit>
    </form></Dialog>
}
