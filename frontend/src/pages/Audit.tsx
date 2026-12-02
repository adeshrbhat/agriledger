import { useState } from 'react'
import { Heading, Pager, Panel, Table, Waiting } from '../components/ui'
import { useData } from '../hooks/data'
import { query, type Row } from '../services/api'
import { dateText } from '../utils/format'

export default function Audit() {
  const [page,setPage] = useState(0)
  const data = useData<Row[]>(query('/audit-logs',{ page }))
  return <><Heading title="Audit log" subtitle="Review account activity and changes to workforce and financial records."/>
    <Panel title="Recent activity"><Waiting loading={data.isPending} error={data.error}><Table rows={data.data ?? []} columns={[
      ['created_at','Date',row => dateText(row.created_at)], ['username','Username'], ['action','Type'],
      ['entity_id','Record ID'], ['reason','Reason',row => row.reason || '—'],
      ['changes','Changes',row => <details><summary>{String(row.action)}</summary><pre>{row.previous_values}{'\n'}{row.updated_values}</pre></details>],
    ]}/><Pager page={page} count={data.data?.length ?? 0} change={setPage}/></Waiting></Panel></>
}
