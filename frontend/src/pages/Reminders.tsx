import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { currency, dated } from '../components/business'
import { Heading, Panel, Table, Waiting } from '../components/ui'
import { useData } from '../hooks/data'
import type { Row } from '../services/api'

export default function Reminders(){
  const {t}=useTranslation()
  const data=useData<{stock:Row[];invoices:Row[];equipment:Row[];wages:Row[]}>('/business/overview/reminders')
  return <>
    <Heading title="Notifications"/>
    <Waiting loading={data.isPending} error={data.error}>{data.data&&<>
      <Panel title="Low and out of stock" actions={<Link className="text-link" to="/inventory">{t('Inventory')}</Link>}>
        <Table rows={data.data.stock} columns={[[ 'name','Item'],['quantity','Quantity'],['unit','Unit'],['reorder_level','Reorder level']]}/>
      </Panel>
      <Panel title="Due invoices" actions={<Link className="text-link" to="/finance">{t('Finance')}</Link>}>
        <Table rows={data.data.invoices} columns={[[ 'id','Invoice'],['contact','Contact'],dated('due_on','Due date'),currency('outstanding','Outstanding')]}/>
      </Panel>
      <Panel title="Equipment service due" actions={<Link className="text-link" to="/plantations">{t('Plantation operations')}</Link>}>
        <Table rows={data.data.equipment} columns={[[ 'name','Asset'],dated('next_service','Next service')]}/>
      </Panel>
      <Panel title="Pending wages" actions={<Link className="text-link" to="/payments">{t('Payments')}</Link>}>
        <Table rows={data.data.wages} columns={[[ 'name','Employee'],currency('outstanding','Outstanding wages')]}/>
      </Panel>
    </>}</Waiting>
  </>
}
