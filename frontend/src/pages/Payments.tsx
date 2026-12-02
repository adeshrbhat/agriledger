import { ArrowDownToLine, ReceiptText } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { useSearchParams } from 'react-router-dom'
import { Dialog, ErrorNotice, Field, Heading, Panel, Pager, Submit, Table, Waiting, WorkerSelect } from '../components/ui'
import { useData, useFarm, useSave, useWorkers } from '../hooks/data'
import { useOnline } from '../hooks/online'
import { api, query, type Balance, type Row } from '../services/api'
import { dateText, money, paise, rupees } from '../utils/format'

const methods = ['CASH','UPI','BANK_TRANSFER']

export default function Payments() {
  const { t } = useTranslation()
  const [params] = useSearchParams()
  const workers = useWorkers()
  const farm = useFarm()
  const online = useOnline()
  const [worker, setWorker] = useState(params.get('employee') ?? '')
  const [day, setDay] = useState('')
  const [method, setMethod] = useState('')
  const [from, setFrom] = useState('')
  const [to, setTo] = useState('')
  const [amount, setAmount] = useState('')
  const [approved, setApproved] = useState(0)
  const [key, setKey] = useState(() => crypto.randomUUID())
  const [page, setPage] = useState(0)
  const [receipt, setReceipt] = useState<Row>()
  const [reversal, setReversal] = useState<Row>()
  const [invalid, setInvalid] = useState('')
  const date = day || farm.data?.today || ''
  const history = useData<Row[]>(query('/payments', { method, from, to, page }))
  const balance = useData<Balance>(query('/employees/' + worker + '/balance', { date }), Boolean(worker && date))
  const amountPaise = paise(amount) ?? 0
  const available = Math.round((balance.data?.available ?? 0) * 100)
  const advance = Math.max(0, amountPaise - available)
  const save = useSave((data: FormData) => api<Row>('/payments', 'POST', {
    employeeId: Number(worker), amount: rupees(amountPaise), date, method: data.get('method'),
    reference: data.get('reference'), notes: data.get('notes'), confirmAdvance: advance > 0 && approved >= advance,
    approvedAdvanceAmount: advance > 0 && approved >= advance ? rupees(approved) : null,
  }, key), result => {
    setReceipt(result); setApproved(0); setAmount(''); setKey(crypto.randomUUID())
  })
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!online) return
    if (!amountPaise) { setInvalid('Enter a valid amount.'); return }
    setInvalid('')
    if (!balance.data || advance > approved) return
    save.mutate(new FormData(event.currentTarget))
  }
  return <>
    <Heading title="Payments" subtitle="Record cash, UPI and bank payments against employee balances."/>
    <Panel title="Record payment">
      <ErrorNotice error={workers.error ?? farm.error}/>
      <form onSubmit={submit}>
        <div className="form-grid">
          <WorkerSelect workers={workers.data ?? []} value={worker} change={value => { setWorker(value); setApproved(0) }}/>
          <Field label="Payment date"><input type="date" required max={farm.data?.today} value={date} onChange={event => { setDay(event.target.value); setApproved(0) }}/></Field>
          <Field label="Amount"><input required inputMode="decimal" value={amount} onChange={event => { setAmount(event.target.value); setApproved(0); setInvalid('') }}/></Field>
          <Field label="Method"><select name="method">{methods.map(value => <option key={value} value={value}>{t(value)}</option>)}</select></Field>
          <Field label="Reference"><input name="reference" maxLength={120}/></Field>
          <Field label="Notes"><input name="notes" maxLength={500}/></Field>
        </div>
        {worker && <Waiting loading={balance.isPending} error={balance.error}>{balance.data && <div className="pay-preview">
          <h3>{workers.data?.find(item => String(item.id) === worker)?.name}</h3>
          <dl className="details">{[
            ['Wages earned', balance.data.earned], ['Total paid', balance.data.paid], ['Current balance', balance.data.balance],
            ['Available for this date', balance.data.available], ['Amount', amountPaise / 100],
            ['Remaining balance', (Math.round(balance.data.balance * 100) - amountPaise) / 100],
          ].map(([label,value]) => <div key={label}><dt>{t(String(label))}</dt><dd>{money(value)}</dd></div>)}</dl>
          {advance > 0 && <label className="check warning"><input type="checkbox" checked={approved >= advance}
            onChange={event => setApproved(event.target.checked ? advance : 0)}/>{t('Confirm advance')} · {money(advance / 100)}</label>}
        </div>}</Waiting>}
        <ErrorNotice error={invalid ? new Error(invalid) : save.error}/>
        {save.error && <button type="button" className="text-link" onClick={() => { setApproved(0); void balance.refetch() }}>{t('Refresh balance')}</button>}
        {!online && <p role="status">{t('Connect to record a payment.')}</p>}
        <div className="actions"><button type="submit" className="button primary" disabled={!online || !balance.data || save.isPending || advance > approved}>{t(save.isPending ? 'Saving…' : 'Record payment')}</button></div>
      </form>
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
        ['status','Status', row => row.reversed ? t('Reversed') : '—'], ['receipt','', row => <button className="text-link" onClick={() => setReceipt(row)}><ReceiptText size={16}/>{t('Receipt')}</button>],
        ['reverse','', row => row.reversed ? null : <button className="text-link" onClick={() => setReversal(row)}>{t('Reverse')}</button>],
      ]}/><Pager page={page} count={history.data?.length ?? 0} change={setPage}/></Waiting>
    </Panel>
    {receipt && <Dialog title="Receipt" close={() => setReceipt(undefined)}><div className="print-receipt">
      <h3>AgriLedger · {t('Receipt')} #{receipt.id}</h3><dl className="details">
        {([['Employee', receipt.employee], ['Amount', money(receipt.amount)], ['Payment date', dateText(receipt.payment_date)],
          ['Method', t(String(receipt.method))], ['Type', t(String(receipt.payment_type))], ['Reference', receipt.reference || '—'], ['Advance', money(receipt.advance_amount)],
          ['Status', receipt.reversed ? t('Reversed') : '—']] as const).map(([label,value]) => <div key={label}><dt>{t(label)}</dt><dd>{value}</dd></div>)}</dl>
      </div><button className="button secondary" onClick={() => window.print()}><ArrowDownToLine size={16}/>{t('Print receipt')}</button></Dialog>}
    {reversal && <Reverse row={reversal} close={() => setReversal(undefined)}/>}
  </>
}

function Reverse({ row, close }: { row: Row; close: () => void }) {
  const { t } = useTranslation()
  const save = useSave((reason: FormDataEntryValue | null) => api('/payments/' + row.id + '/reverse', 'POST', { reason }), close)
  return <Dialog title="Reverse payment" close={close}><p>{row.employee} · {money(row.amount)} · {t(String(row.method))}</p>
    <form onSubmit={event => { event.preventDefault(); save.mutate(new FormData(event.currentTarget).get('reason')) }}>
      <Field label="Reason"><textarea name="reason" maxLength={500} required/></Field><ErrorNotice error={save.error}/><Submit busy={save.isPending}>Reverse</Submit>
    </form></Dialog>
}
