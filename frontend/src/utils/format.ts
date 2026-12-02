export const money = (value: unknown) => new Intl.NumberFormat('en-IN', {
  style: 'currency', currency: 'INR', minimumFractionDigits: 2,
}).format(Number(value ?? 0))

export function paise(value: string) {
  if (!/^\d{1,12}(?:\.\d{1,2})?$/.test(value)) return undefined
  const [rupees, fraction = ''] = value.split('.')
  return Number(rupees) * 100 + Number(fraction.padEnd(2, '0'))
}

export const rupees = (value: number) => (value / 100).toFixed(2)
export const dateText = (value: unknown) => String(value ?? '').slice(0, 10).split('-').reverse().join('-')
export const hours = (value: unknown) => {
  const minutes = Number(value ?? 0)
  return Math.floor(minutes / 60) + 'h ' + minutes % 60 + 'm'
}
