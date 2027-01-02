import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Bot, Mail, MapPin, QrCode, RefreshCw, Trash2, Wrench } from 'lucide-react'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { fetchAdminNewsletterSubscriptions } from '../../../shared/api/newsletterApi'
import { Badge, Button, Card, ErrorBanner, MoneyText, useToast } from '../../../shared/ui'
import { formatDateTimeVN } from '../../../shared/utils/format'
import {
  fetchQuoteMaintenanceStatus,
  fetchSystemIntegrationsStatus,
  runQuoteCleanup,
} from '../maintenanceApi'

export function AdminMaintenancePage() {
  const { toast } = useToast()
  const queryClient = useQueryClient()

  const maintenanceQuery = useQuery({
    queryKey: ['admin', 'checkout', 'maintenance'],
    queryFn: fetchQuoteMaintenanceStatus,
  })

  const integrationsQuery = useQuery({
    queryKey: ['admin', 'system', 'integrations'],
    queryFn: fetchSystemIntegrationsStatus,
  })

  const newsletterQuery = useQuery({
    queryKey: ['admin', 'newsletter', 'subscriptions'],
    queryFn: fetchAdminNewsletterSubscriptions,
  })

  const cleanupMutation = useMutation({
    mutationFn: (dryRun: boolean) => runQuoteCleanup(dryRun),
    onSuccess: result => {
      toast(
        result.dryRun
          ? `Chạy thử xong: hiện có ${result.eligibleBefore} báo giá chưa dùng đã quá hạn lưu giữ.`
          : `Đã dọn ${result.deleted} báo giá quá hạn (còn lại ${result.eligibleAfter}).`,
        'success',
      )
      void queryClient.invalidateQueries({ queryKey: ['admin', 'checkout', 'maintenance'] })
    },
    onError: err => {
      toast(normalizeApiError(err).message, 'error')
    },
  })

  const status = maintenanceQuery.data
  const integrations = integrationsQuery.data
  const subscribers = newsletterQuery.data ?? []
  const firstError = maintenanceQuery.error ?? integrationsQuery.error ?? newsletterQuery.error

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-extrabold text-slate-900">Vận hành giao hàng, bảo trì &amp; tích hợp</h1>
          <p className="mt-1 text-xs text-slate-500">
            Quản lý dọn dẹp báo giá giao hàng quá hạn, bảng phí vận chuyển, trạng thái dịch vụ ngoài (Google Maps, Gmail OTP, QR ngân hàng, AI Gemini + Zalo) và danh sách đăng ký ưu đãi.
          </p>
        </div>
        <Button
          size="sm"
          variant="outline"
          onClick={() => {
            void maintenanceQuery.refetch()
            void integrationsQuery.refetch()
            void newsletterQuery.refetch()
          }}
        >
          <RefreshCw size={14} /> Làm mới
        </Button>
      </div>

      {firstError && <ErrorBanner message={normalizeApiError(firstError).message} />}

      {/* 1. Bảo trì Quote & Bảng phí giao hàng */}
      <Card className="p-5 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-2">
            <Wrench size={18} className="text-blue-600" />
            <h2 className="text-base font-bold text-slate-900">Bảo trì báo giá giao hàng (Checkout Quotes)</h2>
          </div>
          <div className="flex flex-wrap gap-2">
            <Button
              size="sm"
              variant="outline"
              disabled={cleanupMutation.isPending}
              onClick={() => cleanupMutation.mutate(true)}
            >
              Chạy thử (Dry-run)
            </Button>
            <Button
              size="sm"
              variant="danger"
              disabled={cleanupMutation.isPending}
              onClick={() => cleanupMutation.mutate(false)}
            >
              <Trash2 size={14} /> Dọn 1 batch quote quá hạn
            </Button>
          </div>
        </div>

        {maintenanceQuery.isPending ? (
          <p role="status" className="text-xs text-slate-500">Đang tải thông số bảo trì...</p>
        ) : status ? (
          <div className="space-y-4">
            <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4 text-xs">
              <div className="rounded-xl border border-slate-200 bg-slate-50 p-3">
                <span className="text-slate-500 block">Quote chưa dùng quá hạn</span>
                <strong className="font-code text-lg text-amber-700">{status.eligible}</strong>
              </div>
              <div className="rounded-xl border border-slate-200 bg-slate-50 p-3">
                <span className="text-slate-500 block">Chu kỳ dọn tự động</span>
                <strong className="text-slate-900">
                  {status.cleanup.enabled ? 'Đang bật' : 'Đang tắt'} · giữ {status.cleanup.retentionHours} giờ
                </strong>
              </div>
              <div className="rounded-xl border border-slate-200 bg-slate-50 p-3">
                <span className="text-slate-500 block">Kích thước batch tối đa</span>
                <strong className="font-code text-slate-900">{status.cleanup.batchSize} dòng / lần</strong>
              </div>
              <div className="rounded-xl border border-slate-200 bg-slate-50 p-3">
                <span className="text-slate-500 block">Phiên bản bảng phí</span>
                <strong className="font-code text-slate-900">{status.policyVersion}</strong>
              </div>
            </div>

            {status.lastRun && (
              <div className="rounded-xl border border-blue-200 bg-blue-50/70 p-3 text-xs text-blue-950">
                <strong>Lần chạy gần nhất ({status.lastRun.dryRun ? 'Chạy thử' : 'Dọn thật'}):</strong>{' '}
                {formatDateTimeVN(status.lastRun.scannedAt)} · Trước khi dọn: {status.lastRun.eligibleBefore} · Đã xóa:{' '}
                <strong>{status.lastRun.deleted}</strong> · Còn lại: {status.lastRun.eligibleAfter}.
              </div>
            )}

            <div className="grid gap-3 sm:grid-cols-3 text-xs">
              <div className="rounded-xl border border-slate-200 p-3 space-y-1">
                <div className="font-bold text-slate-900">Nhận tại cửa hàng</div>
                <div className="text-emerald-700 font-semibold">Miễn phí (0 đ)</div>
                <div className="text-slate-500">{status.tariffs.pickupEtaLabel}</div>
              </div>
              <div className="rounded-xl border border-slate-200 p-3 space-y-1">
                <div className="font-bold text-slate-900">Giao tiêu chuẩn ({status.tariffs.standard.etaLabel})</div>
                <div>
                  Cơ bản: <MoneyText amount={status.tariffs.standard.baseFee} /> (tối đa{' '}
                  {(status.tariffs.standard.includedMeters / 1000).toFixed(1)} km)
                </div>
                <div className="text-slate-500">
                  Phụ thu: <MoneyText amount={status.tariffs.standard.extraPerKm} />/km · Giới hạn{' '}
                  {(status.tariffs.standard.maxMeters / 1000).toFixed(0)} km
                </div>
              </div>
              <div className="rounded-xl border border-slate-200 p-3 space-y-1">
                <div className="font-bold text-slate-900">Giao nhanh ({status.tariffs.express.etaLabel})</div>
                <div>
                  Cơ bản: <MoneyText amount={status.tariffs.express.baseFee} /> (tối đa{' '}
                  {(status.tariffs.express.includedMeters / 1000).toFixed(1)} km)
                </div>
                <div className="text-slate-500">
                  Phụ thu: <MoneyText amount={status.tariffs.express.extraPerKm} />/km · Giới hạn{' '}
                  {(status.tariffs.express.maxMeters / 1000).toFixed(0)} km
                </div>
              </div>
            </div>
          </div>
        ) : null}
      </Card>

      {/* 2. Trạng thái tích hợp dịch vụ ngoài */}
      <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-4">
        <Card className="p-4 space-y-2 text-xs">
          <div className="flex items-center justify-between">
            <span className="inline-flex items-center gap-1.5 font-bold text-slate-900">
              <MapPin size={15} className="text-blue-600" /> Tuyến giao hàng (Maps)
            </span>
            <Badge tone={integrations?.delivery.provider === 'GOOGLE' ? 'emerald' : 'amber'}>
              {integrations?.delivery.provider ?? '—'}
            </Badge>
          </div>
          <p className="text-slate-600">Điểm xuất phát: {integrations?.delivery.originAddress || '—'}</p>
          <p className="text-slate-500">
            Google API Key &amp; Place ID:{' '}
            <strong>{integrations?.delivery.googleConfigured ? 'Đã cấu hình qua .env' : 'Chưa cấu hình (đang dùng chế độ demo/fixture)'}</strong>
          </p>
        </Card>

        <Card className="p-4 space-y-2 text-xs">
          <div className="flex items-center justify-between">
            <span className="inline-flex items-center gap-1.5 font-bold text-slate-900">
              <Mail size={15} className="text-blue-600" /> Email OTP (Gmail SMTP)
            </span>
            <Badge tone={integrations?.mail.enabled ? 'emerald' : 'slate'}>
              {integrations?.mail.enabled ? 'Đang bật' : 'Đang tắt'}
            </Badge>
          </div>
          <p className="text-slate-600">
            Máy chủ: <code className="font-code">{integrations?.mail.host}:{integrations?.mail.port}</code>
          </p>
          <p className="text-slate-500">
            Thông tin đăng nhập SMTP: <strong>{integrations?.mail.credentialsConfigured ? 'Đã cấu hình' : 'Chưa đặt'}</strong> · Khóa OTP:{' '}
            <strong>{integrations?.mail.otpKeyConfigured ? 'Đã đặt' : 'Chưa đặt'}</strong>
          </p>
        </Card>

        <Card className="p-4 space-y-2 text-xs">
          <div className="flex items-center justify-between">
            <span className="inline-flex items-center gap-1.5 font-bold text-slate-900">
              <QrCode size={15} className="text-blue-600" /> Chuyển khoản QR
            </span>
            <Badge tone={integrations?.payment.schedulerEnabled ? 'emerald' : 'amber'}>
              {integrations?.payment.schedulerEnabled ? 'Tự động hết hạn: Bật' : 'Tự động hết hạn: Tắt'}
            </Badge>
          </div>
          <p className="text-slate-600">
            {integrations?.payment.bankName} · <code className="font-code font-bold">{integrations?.payment.accountNumber}</code>
            {integrations?.payment.vietqrBankBin ? (
              <>
                {' '}· VietQR BIN <code className="font-code font-bold text-blue-700">{integrations.payment.vietqrBankBin}</code>
              </>
            ) : (
              ' · Chưa đặt BIN VietQR'
            )}
          </p>
          <p className="text-slate-500">
            Chủ TK: {integrations?.payment.accountHolder} · Khung giờ: {integrations?.payment.qrWindow}
          </p>
        </Card>

        <Card className="p-4 space-y-2 text-xs">
          <div className="flex items-center justify-between">
            <span className="inline-flex items-center gap-1.5 font-bold text-slate-900">
              <Bot size={15} className="text-blue-600" /> Trợ lý AI (Gemini + Zalo)
            </span>
            <Badge tone={integrations?.ai?.enabled ? (integrations.ai.geminiConfigured ? 'emerald' : 'amber') : 'slate'}>
              {integrations?.ai?.enabled
                ? integrations.ai.geminiConfigured
                  ? 'Gemini Live'
                  : 'Fallback DB'
                : 'Đang tắt'}
            </Badge>
          </div>
          <p className="text-slate-600">
            Model: <code className="font-code font-bold">{integrations?.ai?.model || '—'}</code>
          </p>
          <p className="text-slate-500">
            Gemini API Key:{' '}
            <strong>{integrations?.ai?.geminiConfigured ? 'Đã cấu hình' : 'Chưa đặt (tư vấn từ DB)'}</strong> · Zalo:{' '}
            <strong>{integrations?.ai?.zaloConfigured ? 'Đã cấu hình' : 'Chưa đặt'}</strong>
          </p>
        </Card>
      </div>

      {/* 3. Danh sách đăng ký nhận ưu đãi cuối tuần */}
      <Card className="p-5 space-y-3">
        <div className="flex items-center justify-between">
          <h2 className="text-base font-bold text-slate-900">
            Email đăng ký nhận ưu đãi cuối tuần ({subscribers.length})
          </h2>
          <Badge tone="blue">PostgreSQL thật</Badge>
        </div>
        {newsletterQuery.isPending ? (
          <p className="text-xs text-slate-500">Đang tải danh sách đăng ký...</p>
        ) : subscribers.length === 0 ? (
          <p className="text-xs text-slate-500">Chưa có email đăng ký từ chân trang cửa hàng.</p>
        ) : (
          <div className="divide-y divide-slate-100 text-xs">
            {subscribers.map(sub => (
              <div key={sub.id} className="flex flex-wrap items-center justify-between gap-2 py-2">
                <span className="font-code font-semibold text-slate-800">{sub.email}</span>
                <span className="text-slate-400">{formatDateTimeVN(sub.subscribedAt)}</span>
              </div>
            ))}
          </div>
        )}
      </Card>
    </div>
  )
}
