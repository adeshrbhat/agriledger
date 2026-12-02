export const presets = ['Today','Yesterday','Last 7 days','This week','Last week','Last 30 days',
  'This month','Last month','Last 3 months','Last 6 months','This quarter','Last quarter','Last 12 months',
  'This calendar year','Last calendar year','Current financial year','Previous financial year','All time','Custom dates'] as const
export type Preset = typeof presets[number]

export function dates(preset: Preset,today:string) {
  const day=new Date(today+'T00:00:00Z')
  const y=day.getUTCFullYear(),m=day.getUTCMonth(),d=day.getUTCDate()
  const iso=(year:number,month:number,day:number)=>new Date(Date.UTC(year,month,day)).toISOString().slice(0,10)
  const ago=(days:number)=>iso(y,m,d-days)
  const monday=(day.getUTCDay()+6)%7
  const quarter=m-m%3
  const fy=m>=3?y:y-1
  let from:string
  let to=today
  switch(preset) {
    case 'Yesterday': from=ago(1);to=from;break
    case 'Last 7 days': from=ago(6);break
    case 'This week': from=ago(monday);break
    case 'Last week': from=ago(monday+7);to=ago(monday+1);break
    case 'Last 30 days': from=ago(29);break
    case 'This month': from=iso(y,m,1);break
    case 'Last month': from=iso(y,m-1,1);to=iso(y,m,0);break
    case 'Last 3 months': from=iso(y,m-2,1);break
    case 'Last 6 months': from=iso(y,m-5,1);break
    case 'This quarter': from=iso(y,quarter,1);break
    case 'Last quarter': from=iso(y,quarter-3,1);to=iso(y,quarter,0);break
    case 'Last 12 months': from=iso(y,m-11,1);break
    case 'This calendar year': from=iso(y,0,1);break
    case 'Last calendar year': from=iso(y-1,0,1);to=iso(y-1,11,31);break
    case 'Current financial year': from=iso(fy,3,1);break
    case 'Previous financial year': from=iso(fy-1,3,1);to=iso(fy,2,31);break
    case 'All time': from='1900-01-01';break
    default: from=today
  }
  return {from,to}
}
