import { describe, expect, it } from 'vitest'
import { dateText, money, paise, rupees } from './format'

describe('money and dates', () => {
  it('parses INR to integer paise without binary floating point', () => {
    expect(paise('120.03')).toBe(12003)
    expect(paise('00020.5')).toBe(2050)
    expect(rupees(12003)).toBe('120.03')
    for (const invalid of ['', '1e2', '-20', '1.001', '1234567890123']) expect(paise(invalid)).toBeUndefined()
  })
  it('uses Indian currency grouping and date labels', () => {
    expect(money(125500)).toBe('₹1,25,500.00')
    expect(dateText('2026-12-02')).toBe('02-12-2026')
  })
})
