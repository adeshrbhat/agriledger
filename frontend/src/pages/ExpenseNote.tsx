import { useState } from 'react'
import { useMutation } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { DateField, NumberField, Picker, TextField } from '../components/business'
import { ErrorNotice, Field, Panel, Submit, Waiting } from '../components/ui'
import { useData, useSave } from '../hooks/data'
import { api, type Row } from '../services/api'

const endpoint = '/business/expenses'
type Draft = { date: string; items: { description: string; amount: string; category: 'OPERATIONS' | 'LABOUR' }[] }

export default function ExpenseNote({ today }: { today?: string }) {
  const { t } = useTranslation()
  const [text, setText] = useState('')
  const [posted, setPosted] = useState<number[]>([])
  const accounts = useData<Row[]>('/business/accounts')
  const draft = useMutation({
    mutationFn: (note: string) => api<Draft>(endpoint + '/draft', 'POST', { text: note }),
    networkMode: 'always',
  })
  return <Panel title="Type an expense">
    <Waiting loading={accounts.isPending} error={accounts.error}>
      {draft.data && accounts.data ? <ExpenseReview draft={draft.data} accounts={accounts.data} today={today}
        edit={() => draft.reset()} saved={rows => {
          setPosted(rows.map(row => Number(row.id)))
          setText('')
          draft.reset()
        }}/>
        : <form onSubmit={event => {
          event.preventDefault()
          if (text.trim()) { setPosted([]); draft.mutate(text.trim()) }
        }}>
          <p>{t('Use this for paid costs you have not already recorded in AgriLedger.')}</p>
          <Field label="Expense note"><textarea rows={3} maxLength={1000} required disabled={draft.isPending}
            value={text} onChange={event => setText(event.target.value)}
            placeholder={t('Fertilizer sprayed today. Fertilizer ₹1,000 and labour ₹1,000.')}/></Field>
          <ErrorNotice error={draft.error}/>
          {posted.length > 0 && <p role="status">{t('Posted journals')} {posted.map(id => '#' + id).join(', ')}</p>}
          <Submit busy={draft.isPending}>Preview expenses</Submit>
        </form>}
    </Waiting>
  </Panel>
}

function ExpenseReview({ draft, accounts, today, edit, saved }: {
  draft: Draft; accounts: Row[]; today?: string; edit: () => void; saved: (rows: Row[]) => void
}) {
  const { t } = useTranslation()
  const cash = accounts.filter(account => account.kind === 'CASH' || account.kind === 'BANK')
  const categories = accounts.filter(account => account.kind === 'EXPENSE')
  const [account, setAccount] = useState(cash.length === 1 ? String(cash[0].id) : '')
  const [selected, setSelected] = useState(() => draft.items.map(item =>
    String(categories.find(category => category.code === item.category)?.id ?? '')))
  const [keys] = useState(() => draft.items.map(() => crypto.randomUUID()))
  const save = useSave((form: FormData) => api<Row[]>(endpoint + '/batch', 'POST', {
    entries: keys.map((requestKey, index) => ({
      requestKey, kind: 'EXPENSE', date: form.get('date'), accountId: form.get('accountId'),
      description: form.get(`description-${index}`), amount: form.get(`amount-${index}`),
      otherAccountId: form.get(`category-${index}`),
    })),
  }), saved)
  return <form onSubmit={event => {
    event.preventDefault()
    save.mutate(new FormData(event.currentTarget))
  }}>
    <fieldset disabled={save.isPending}>
      <legend>{t('Review expenses')}</legend>
      <div className="form-grid">
        <DateField label="Date" name="date" value={draft.date} max={today}/>
        <Picker label="Cash or bank account" name="accountId" rows={cash} required value={account} change={setAccount}/>
      </div>
      {draft.items.map((item, index) => <div className="form-grid" key={keys[index]}>
        <TextField label="Description" name={`description-${index}`} required limit={500} value={item.description}/>
        <NumberField label="Amount" name={`amount-${index}`} min="0.01" value={item.amount}/>
        <Picker label="Category" name={`category-${index}`} rows={categories} required value={selected[index]}
          change={value => setSelected(current => current.map((id, i) => i === index ? value : id))}/>
      </div>)}
      <div className="actions">
        <Submit busy={save.isPending}>Post expenses</Submit>
        <button type="button" className="button secondary" onClick={edit}>{t('Edit expense note')}</button>
      </div>
    </fieldset>
    <ErrorNotice error={save.error}/>
  </form>
}
