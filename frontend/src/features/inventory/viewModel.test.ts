import { afterEach, describe, expect, it } from 'vitest'
import { AppApiError } from '../../shared/api/httpClient'
import { mockStore } from '../../shared/mock/mockStore'
import type { InventorySku, Supplier } from './types'
import {
  INT32_MAX,
  buildImportSelectionState,
  formatApiError,
  inventoryQueryKeys,
  inventoryQueryScope,
  isAmbiguousWriteError,
  parseRequiredInt,
  resolveAdjustTarget,
} from './viewModel'

afterEach(() => {
  mockStore.reset()
})

describe('parseRequiredInt', () => {
  it('accepts valid base-10 integers including negative when nonZero', () => {
    expect(parseRequiredInt('12', 'Số lượng', { min: 1 })).toEqual({ ok: true, value: 12 })
    expect(parseRequiredInt(' -3 ', 'Chênh lệch', { nonZero: true })).toEqual({ ok: true, value: -3 })
    expect(parseRequiredInt(String(INT32_MAX), 'Số lượng', { min: 1 })).toEqual({
      ok: true,
      value: INT32_MAX,
    })
  })

  it('accepts values beyond int32 when max is MAX_SAFE_INTEGER (unitCost)', () => {
    const bigCost = 5_000_000_000
    expect(parseRequiredInt(String(bigCost), 'Giá vốn', { min: 1, max: Number.MAX_SAFE_INTEGER })).toEqual({
      ok: true,
      value: bigCost,
    })
  })

  it.each(['', '   ', 'NaN', 'Infinity', '1e3', '0x10', '1.5', '2147483648', '0', '-2'])(
    'rejects invalid positive int32 input: %j',
    raw => {
      const result = parseRequiredInt(raw, 'Số lượng', { min: 1 })
      expect(result.ok).toBe(false)
    },
  )

  it('rejects zero when nonZero is true', () => {
    const result = parseRequiredInt('0', 'Chênh lệch', { nonZero: true })
    expect(result.ok).toBe(false)
  })
})

describe('buildImportSelectionState', () => {
  const suppliers: Supplier[] = [
    { id: 10, code: 'NCC-B', name: 'Supplier B', phone: null, email: null, address: null, active: true },
    { id: 20, code: 'NCC-A', name: 'Supplier A', phone: null, email: null, address: null, active: false },
  ]
  const inventoryRows: InventorySku[] = [
    {
      variantId: 201,
      productId: 2,
      productName: 'Laptop A32',
      sku: 'A32',
      configuration: 'i7 / 32GB / 1TB',
      active: true,
      onHand: 1,
      temporaryQty: 0,
      confirmedQty: 0,
      availableQty: 1,
    },
  ]

  it('never auto-selects index 0 when lists load late', () => {
    const state = buildImportSelectionState(suppliers, inventoryRows, '', [{ variantId: '', quantity: '1', unitCost: '1000000' }])
    expect(state.supplierId).toBe('')
    expect(state.lines[0].variantId).toBe('')
  })

  it('clears stale supplierId if supplier disappears or becomes inactive after refetch', () => {
    const inactiveSelected = buildImportSelectionState(suppliers, inventoryRows, '20', [
      { variantId: '201', quantity: '2', unitCost: '15000000' },
    ])
    expect(inactiveSelected.supplierId).toBe('')
    expect(inactiveSelected.lines[0].variantId).toBe('201')
  })

  it('clears variantId if variant no longer exists after refetch', () => {
    const missingVariant = buildImportSelectionState(suppliers, inventoryRows, '10', [
      { variantId: '999', quantity: '2', unitCost: '15000000' },
    ])
    expect(missingVariant.supplierId).toBe('10')
    expect(missingVariant.lines[0].variantId).toBe('')
  })
})

describe('resolveAdjustTarget', () => {
  it('returns the freshest row matching variantId instead of a stale object', () => {
    const rows: InventorySku[] = [
      {
        variantId: 101,
        productId: 1,
        productName: 'Laptop A15',
        sku: 'A15-8',
        configuration: 'i5 / 8GB / 512GB',
        active: true,
        onHand: 7,
        temporaryQty: 1,
        confirmedQty: 2,
        availableQty: 4,
      },
    ]
    expect(resolveAdjustTarget(rows, 101)?.onHand).toBe(7)
    expect(resolveAdjustTarget(rows, 999)).toBeNull()
    expect(resolveAdjustTarget(undefined, 101)).toBeNull()
  })
})

describe('isAmbiguousWriteError & formatApiError', () => {
  it('detects status 0, 502, and 504 as ambiguous write outcomes', () => {
    expect(isAmbiguousWriteError(new AppApiError({ status: 0, code: 'NETWORK_ERROR', message: 'timeout' }))).toBe(true)
    expect(isAmbiguousWriteError(new AppApiError({ status: 502, code: 'HTTP_502', message: 'bad gateway' }))).toBe(true)
    expect(isAmbiguousWriteError(new AppApiError({ status: 504, code: 'HTTP_504', message: 'gateway timeout' }))).toBe(true)
    expect(isAmbiguousWriteError(new AppApiError({ status: 409, code: 'BELOW_HELD_STOCK', message: 'conflict' }))).toBe(false)
    expect(isAmbiguousWriteError(new AppApiError({ status: 400, code: 'VALIDATION_ERROR', message: 'bad' }))).toBe(false)
  })

  it('appends safe fieldErrors to error banner text', () => {
    const err = new AppApiError({
      status: 400,
      code: 'VALIDATION_ERROR',
      message: 'Dữ liệu không hợp lệ.',
      fieldErrors: { code: 'Mã tối đa 40 ký tự.', phone: 'SĐT tối đa 20 ký tự.' },
    })
    expect(formatApiError(err)).toContain('Dữ liệu không hợp lệ.')
    expect(formatApiError(err)).toContain('code: Mã tối đa 40 ký tự.')
    expect(formatApiError(err)).toContain('phone: SĐT tối đa 20 ký tự.')
  })
})

describe('inventoryQueryScope & inventoryQueryKeys', () => {
  it('changes query key scope when mockStore mutates', () => {
    const before = inventoryQueryScope(true, 1)
    const after = inventoryQueryScope(true, 2)
    expect(inventoryQueryKeys.inventory(before)).not.toEqual(inventoryQueryKeys.inventory(after))
    expect(inventoryQueryScope(false, 1)).toBe('real')
    expect(inventoryQueryScope(false, 2)).toBe('real')
  })
})
