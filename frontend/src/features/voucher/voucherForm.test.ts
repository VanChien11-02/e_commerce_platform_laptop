import { describe, expect, it } from 'vitest'
import { fromVietnamInput, toVietnamInput, validateVoucherForm } from './voucherForm'

describe('voucher form', () => {
  it('round trips Vietnam wall time without depending on the computer timezone', () => {
    expect(toVietnamInput('2027-01-01T01:30:00Z')).toBe('2027-01-01T08:30:00.000')
    expect(fromVietnamInput('2027-01-01T08:30')).toBe('2027-01-01T01:30:00.000Z')
    expect(fromVietnamInput('2027-02-30T08:30')).toBeNull()
    expect(fromVietnamInput('')).toBeNull()
  })

  const valid = {
    code: 'lap300', discountType: 'FIXED' as const, discountValue: '300000', maxDiscount: '',
    minOrderSubtotal: '15000000', usageLimit: '', usageLimitPerUser: '2',
    startsAt: '2027-01-01T08:00', endsAt: '2027-02-01T08:00', active: true,
  }
  it('normalizes writable fields and treats empty optional limits as unlimited', () => {
    const result = validateVoucherForm(valid)
    expect(result.errors).toEqual({})
    expect(result.payload).toMatchObject({ code: 'LAP300', usageLimit: null, usageLimitPerUser: 2, maxDiscount: null })
  })
  it('preserves persisted seconds and microseconds when only editing discount', () => {
    const original = { startsAt: '2027-01-01T01:30:10.123456Z', endsAt: '2027-01-01T01:30:59.654321Z' }
    const result = validateVoucherForm({ ...valid, startsAt: toVietnamInput(original.startsAt),
      endsAt: toVietnamInput(original.endsAt) }, original)
    expect(result.errors).toEqual({})
    expect(result.payload).toMatchObject(original)
  })
  it('keeps an unchanged sub-millisecond window editable', () => {
    const original = { startsAt: '2027-01-01T01:30:00.000001Z', endsAt: '2027-01-01T01:30:00.000002Z' }
    expect(validateVoucherForm({ ...valid, startsAt: toVietnamInput(original.startsAt),
      endsAt: toVietnamInput(original.endsAt) }, original).payload).toMatchObject(original)
  })
  it.each(['0', '-1', '1.5', '9007199254740992', 'abc'])('rejects invalid money %s', value => {
    expect(validateVoucherForm({ ...valid, discountValue: value }).errors).toHaveProperty('discountValue')
  })
  it('rejects percentage 101, invalid dates, and fractional or oversized usage counts', () => {
    const result = validateVoucherForm({ ...valid, discountType: 'PERCENTAGE', discountValue: '101',
      endsAt: valid.startsAt, usageLimit: '1.5', usageLimitPerUser: '2147483648' })
    expect(result.errors).toHaveProperty('discountValue')
    expect(result.errors).toHaveProperty('endsAt')
    expect(result.errors).toHaveProperty('usageLimit')
    expect(result.errors).toHaveProperty('usageLimitPerUser')
  })
})
