export type VnClockPreset = '10:00' | '20:31' | '10:31' | 'REAL'

const CLOCK_STORAGE_KEY = 'laptopstore_vn_clock_v1'
const BASE_DATE_VN = '2026-04-15'

type ClockListener = () => void
const listeners = new Set<ClockListener>()

function readInitialPreset(): VnClockPreset {
  if (typeof localStorage === 'undefined') return '10:00'
  const saved = localStorage.getItem(CLOCK_STORAGE_KEY)
  if (saved === '10:00' || saved === '20:31' || saved === '10:31' || saved === 'REAL') {
    return saved
  }
  return '10:00'
}

let currentPreset: VnClockPreset = readInitialPreset()
let customIsoOverride: string | null = null

export function getSimulatedClock(): VnClockPreset {
  return currentPreset
}

export function setSimulatedClock(preset: VnClockPreset): void {
  currentPreset = preset
  customIsoOverride = null
  if (typeof localStorage !== 'undefined') {
    localStorage.setItem(CLOCK_STORAGE_KEY, preset)
  }
  listeners.forEach(fn => fn())
}

export function setSimulatedIso(iso: string | null): void {
  customIsoOverride = iso
  listeners.forEach(fn => fn())
}

export function subscribeClock(listener: ClockListener): () => void {
  listeners.add(listener)
  return () => listeners.delete(listener)
}

export function getVnNow(): Date {
  if (customIsoOverride) {
    return new Date(customIsoOverride)
  }
  if (currentPreset === 'REAL') {
    return new Date()
  }
  return new Date(`${BASE_DATE_VN}T${currentPreset}:00+07:00`)
}

export function getVnHourMinute(date: Date = getVnNow()): { hour: number; minute: number; second: number } {
  const parts = new Intl.DateTimeFormat('en-GB', {
    timeZone: 'Asia/Ho_Chi_Minh',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
    hour12: false,
  }).formatToParts(date)

  const get = (type: string) => Number(parts.find(p => p.type === type)?.value ?? 0)
  return {
    hour: get('hour') % 24,
    minute: get('minute'),
    second: get('second'),
  }
}

export function isQrWindowOpen(now: Date = getVnNow()): boolean {
  const { hour, minute } = getVnHourMinute(now)
  const totalMinutes = hour * 60 + minute
  // Open from 08:00 (480) to strictly before 20:30 (1230) Asia/Ho_Chi_Minh
  return totalMinutes >= 8 * 60 && totalMinutes < 20 * 60 + 30
}

export function formatVnClockLabel(now: Date = getVnNow()): string {
  const { hour, minute } = getVnHourMinute(now)
  const hh = String(hour).padStart(2, '0')
  const mm = String(minute).padStart(2, '0')
  return `${hh}:${mm} (VN)`
}
