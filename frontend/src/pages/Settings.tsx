import { useTranslation } from 'react-i18next'
import { ErrorNotice, Field, Heading, Panel, Submit, Waiting } from '../components/ui'
import { useWorkspace } from '../contexts/workspace'
import { useData, useFarm, useSave } from '../hooks/data'
import { api, type Row } from '../services/api'

export default function Settings({ dark, theme }: { dark: boolean; theme: (dark: boolean) => void }) {
  const { t, i18n } = useTranslation()
  const { owner } = useWorkspace()
  const data = useFarm()
  const accounts = useData<Row[]>('/auth/users', owner)
  const save = useSave((input: FormData) => api('/settings','PUT',Object.fromEntries(input)))
  const reset = useSave((input: FormData) => api('/auth/users/' + input.get('user') + '/password','PUT',{ password: input.get('password') }))
  return <>
    <Heading title="Settings" subtitle="Manage farm details and your workspace preferences."/>
    <Panel title="Farm details"><Waiting loading={data.isPending} error={data.error}>{data.data && <form onSubmit={event => {
      event.preventDefault(); if (owner) save.mutate(new FormData(event.currentTarget))
    }}>
      <div className="form-grid"><Field label="Farm name"><input name="name" readOnly={!owner} required maxLength={120} defaultValue={data.data.name}/></Field>
        <Field label="Location"><input name="location" readOnly={!owner} maxLength={160} defaultValue={data.data.location}/></Field></div>
      <dl className="details"><div><dt>{t('Time zone')}</dt><dd>{data.data.timezone}</dd></div><div><dt>{t('Currency')}</dt><dd>{data.data.currency}</dd></div></dl>
      <ErrorNotice error={save.error}/>{owner && <Submit busy={save.isPending}/>}
    </form>}</Waiting></Panel>
    <Panel title="Appearance"><div className="form-grid">
      <Field label="Language"><select value={i18n.language} onChange={event => void i18n.changeLanguage(event.target.value)}><option value="en">English</option><option value="kn">ಕನ್ನಡ</option></select></Field>
      <Field label="Appearance"><select value={dark ? 'dark' : 'light'} onChange={event => theme(event.target.value === 'dark')}>
        <option value="light">{t('Light')}</option><option value="dark">{t('Dark')}</option></select></Field>
    </div></Panel>
    {owner && <Panel title="Reset account password"><Waiting loading={accounts.isPending} error={accounts.error}>
      <form onSubmit={event => {
        event.preventDefault()
        const form = event.currentTarget
        if (window.confirm(t('Reset the password and sign this user out of their sessions?'))) {
          reset.mutate(new FormData(form), { onSuccess: () => form.reset() })
        }
      }}>
        <div className="form-grid"><Field label="Username"><select name="user" required>
          {accounts.data?.map(account => <option key={String(account.id)} value={String(account.id)}>{account.username}</option>)}
        </select></Field><Field label="Password"><input type="password" name="password" minLength={12} maxLength={72} autoComplete="new-password" required/></Field></div>
        <ErrorNotice error={reset.error}/><Submit busy={reset.isPending}>Reset password</Submit>
      </form>
    </Waiting></Panel>}
  </>
}
