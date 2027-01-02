import { isModuleMockEnabled } from '../../shared/api/featureFlags'
import { httpClient } from '../../shared/api/httpClient'

export interface QuoteCleanupSettingsDto {
  enabled: boolean
  retentionHours: number
  batchSize: number
  fixedDelayMs: number
}

export interface QuoteCleanupRunDto {
  dryRun: boolean
  scannedAt: string
  cutoff: string
  eligibleBefore: number
  deleted: number
  eligibleAfter: number
}

export interface DistanceTierDto {
  baseFee: number
  includedMeters: number
  extraPerKm: number
  maxMeters: number
  etaLabel: string
}

export interface DeliveryTariffsDto {
  pickupEtaLabel: string
  standard: DistanceTierDto
  express: DistanceTierDto
}

export interface QuoteMaintenanceStatusDto {
  cleanup: QuoteCleanupSettingsDto
  asOf: string
  cutoff: string
  eligible: number
  lastRun: QuoteCleanupRunDto | null
  policyVersion: string
  tariffs: DeliveryTariffsDto
}

export interface SystemIntegrationsStatusDto {
  delivery: {
    provider: string
    originAddress: string
    policyVersion: string
    googleConfigured: boolean
  }
  mail: {
    enabled: boolean
    host: string
    port: number
    fromName: string
    credentialsConfigured: boolean
    otpKeyConfigured: boolean
  }
  payment: {
    bankName: string
    accountNumber: string
    receivingAccount: string
    accountHolder: string
    supportPhone: string
    schedulerEnabled: boolean
    vietqrBankBin: string
    qrWindow: string
  }
  ai?: {
    enabled: boolean
    model: string
    geminiConfigured: boolean
    zaloConfigured: boolean
    zaloDisplayName: string
  }
}

export async function fetchQuoteMaintenanceStatus(): Promise<QuoteMaintenanceStatusDto> {
  if (isModuleMockEnabled('checkout')) {
    const now = new Date().toISOString()
    return {
      cleanup: { enabled: true, retentionHours: 24, batchSize: 200, fixedDelayMs: 3600000 },
      asOf: now,
      cutoff: now,
      eligible: 0,
      lastRun: null,
      policyVersion: 'demo-mock',
      tariffs: {
        pickupEtaLabel: 'Sau khi cửa hàng xác nhận sẵn sàng',
        standard: { baseFee: 20000, includedMeters: 5000, extraPerKm: 3000, maxMeters: 50000, etaLabel: '1–2 ngày' },
        express: { baseFee: 35000, includedMeters: 3000, extraPerKm: 5000, maxMeters: 20000, etaLabel: '2–4 giờ' },
      },
    }
  }
  const res = await httpClient.get<QuoteMaintenanceStatusDto>('/admin/checkout/maintenance')
  return res.data
}

export async function runQuoteCleanup(dryRun: boolean): Promise<QuoteCleanupRunDto> {
  if (isModuleMockEnabled('checkout')) {
    const now = new Date().toISOString()
    return { dryRun, scannedAt: now, cutoff: now, eligibleBefore: 0, deleted: 0, eligibleAfter: 0 }
  }
  const res = await httpClient.post<QuoteCleanupRunDto>('/admin/checkout/quotes/cleanup', { dryRun })
  return res.data
}

export async function fetchSystemIntegrationsStatus(): Promise<SystemIntegrationsStatusDto> {
  if (isModuleMockEnabled('auth')) {
    return {
      delivery: { provider: 'DEMO_MOCK', originAddress: '227 Nguyễn Văn Cừ, TP.HCM', policyVersion: 'demo', googleConfigured: false },
      mail: { enabled: false, host: 'smtp.gmail.com', port: 587, fromName: 'LaptopStore', credentialsConfigured: false, otpKeyConfigured: false },
      payment: {
        bankName: 'Vietcombank (VCB)',
        accountNumber: '1029384756',
        receivingAccount: 'VCB-1029384756',
        accountHolder: 'CONG TY LAPTOP STORE DEMO',
        supportPhone: '1900 1234 (Mô phỏng)',
        schedulerEnabled: true,
        vietqrBankBin: '',
        qrWindow: '08:00–20:30 (Asia/Ho_Chi_Minh)',
      },
      ai: {
        enabled: true,
        model: 'gemini-2.5-flash',
        geminiConfigured: false,
        zaloConfigured: false,
        zaloDisplayName: 'Nhân viên tư vấn LaptopStore',
      },
    }
  }
  const res = await httpClient.get<SystemIntegrationsStatusDto>('/admin/system/integrations')
  return res.data
}
