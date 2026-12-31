import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Plus } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { isModuleMockEnabled } from '../../../shared/api/featureFlags'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { useAuth } from '../../../shared/auth/AuthContext'
import { useStoreVersion } from '../../../shared/mock/useMockStore'
import { Badge, Button, DataTable, ErrorBanner, Modal, MoneyText, useToast } from '../../../shared/ui'
import { listAdminVouchers, saveAdminVoucher, setAdminVoucherActive } from '../api'
import type { AdminVoucher, DiscountType, SaveVoucherPayload } from '../types'
import { toVietnamInput, validateVoucherForm, type VoucherFormValues } from '../voucherForm'

const inputStyle = 'w-full rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100'
const formatWindow = (iso: string) => new Intl.DateTimeFormat('vi-VN', {
  dateStyle: 'short', timeStyle: 'short', timeZone: 'Asia/Ho_Chi_Minh',
}).format(new Date(iso))

function formFor(voucher?: AdminVoucher): VoucherFormValues {
  const now = Date.now()
  return {
    code: voucher?.code ?? '', discountType: voucher?.discountType ?? 'FIXED',
    discountValue: String(voucher?.discountValue ?? 300000),
    maxDiscount: voucher?.maxDiscount == null ? '' : String(voucher.maxDiscount),
    minOrderSubtotal: String(voucher?.minOrderSubtotal ?? 15000000),
    usageLimit: voucher ? String(voucher.usageLimit ?? '') : '50',
    usageLimitPerUser: voucher ? String(voucher.usageLimitPerUser ?? '') : '2',
    startsAt: toVietnamInput(voucher?.startsAt ?? new Date(now).toISOString()),
    endsAt: toVietnamInput(voucher?.endsAt ?? new Date(now + 30 * 86400000).toISOString()),
    active: voucher?.active ?? true,
  }
}

export function AdminVouchersPage() {
  const { user: admin } = useAuth()
  const { toast } = useToast()
  const cache = useQueryClient()
  const mockVersion = useStoreVersion()
  const demo = isModuleMockEnabled('voucher')
  const [modalOpen, setModalOpen] = useState(false)
  const [editing, setEditing] = useState<AdminVoucher>()
  const [form, setForm] = useState<VoucherFormValues>(() => formFor())
  const [fields, setFields] = useState<Record<string, string>>({})
  const [formError, setFormError] = useState('')
  const vouchers = useQuery({
    queryKey: ['admin-vouchers', admin?.id, demo ? mockVersion : 'real'],
    queryFn: listAdminVouchers, enabled: admin?.role === 'ADMIN', retry: false,
  })
  const save = useMutation({
    mutationFn: (payload: SaveVoucherPayload & { id?: number }) => saveAdminVoucher(admin!.id, payload),
    retry: false,
    onSuccess: async voucher => {
      setModalOpen(false)
      toast('Đã lưu mã ' + voucher.code + '.', 'success')
      await cache.invalidateQueries({ queryKey: ['admin-vouchers'] })
    },
    onError: failure => {
      const error = normalizeApiError(failure)
      setFormError(error.message)
      setFields(error.fieldErrors ?? {})
    },
  })
  const active = useMutation({
    mutationFn: (voucher: AdminVoucher) => setAdminVoucherActive(admin!.id, voucher.id, !voucher.active),
    retry: false,
    onSuccess: async voucher => {
      toast('Đã ' + (voucher.active ? 'bật' : 'tắt') + ' mã ' + voucher.code + '.', 'success')
      await cache.invalidateQueries({ queryKey: ['admin-vouchers'] })
    },
  })
  const busy = save.isPending || active.isPending
  const open = (voucher?: AdminVoucher) => {
    setEditing(voucher); setForm(formFor(voucher)); setFields({}); setFormError('')
    save.reset(); active.reset(); setModalOpen(true)
  }
  const submit = (event: FormEvent) => {
    event.preventDefault()
    if (busy) return
    const result = validateVoucherForm(form, editing)
    setFields(result.errors); setFormError('')
    if (result.payload) save.mutate({ ...result.payload, id: editing?.id })
  }
  const change = <K extends keyof VoucherFormValues>(key: K, value: VoucherFormValues[K]) => {
    setForm(current => ({ ...current, [key]: value }))
    setFields(current => { const next = { ...current }; delete next[key]; return next })
  }
  const field = (key: Exclude<keyof VoucherFormValues, 'discountType' | 'active'>, label: string,
    type = 'text', placeholder?: string) => <div>
    <label htmlFor={'voucher-' + key} className="mb-1 block text-xs font-semibold text-slate-700">{label}</label>
    <input id={'voucher-' + key} type={type} value={form[key]} placeholder={placeholder}
      step={type === 'number' ? '1' : type === 'datetime-local' ? '0.001' : undefined} min={type === 'number' ? '0' : undefined}
      maxLength={key === 'code' ? 40 : undefined} className={inputStyle}
      aria-invalid={!!fields[key]} aria-describedby={fields[key] ? 'error-' + key : undefined}
      onChange={e => change(key, e.target.value)} />
    {fields[key] && <p id={'error-' + key} role="alert" className="mt-1 text-xs text-rose-700">{fields[key]}</p>}
  </div>

  return <div className="space-y-5">
    <div className="flex flex-wrap items-center justify-between gap-3">
      <div><h1 className="text-xl font-extrabold text-slate-900">Quản lý Voucher ưu đãi</h1>
        <p className="mt-1 text-xs text-slate-500">Giảm tiền hoặc phần trăm, thời gian hiệu lực và giới hạn lượt. Thời gian theo giờ Việt Nam (UTC+7).</p></div>
      <Button disabled={busy} onClick={() => open()}><Plus size={16} /> Tạo mã mới</Button>
    </div>
    {vouchers.isLoading && <p role="status">Đang tải voucher…</p>}
    {vouchers.error && <div className="space-y-2"><ErrorBanner message={normalizeApiError(vouchers.error).message} />
      <Button variant="outline" onClick={() => void vouchers.refetch()}>Thử lại</Button></div>}
    {active.error && <ErrorBanner message={normalizeApiError(active.error).message} onDismiss={() => active.reset()} />}
    {vouchers.data && <DataTable rows={vouchers.data} rowKey={v => v.id} columns={[
      { key: 'code', header: 'Mã', render: v => <strong className="font-code">{v.code}</strong> },
      { key: 'discount', header: 'Ưu đãi', render: v => <div>{v.discountType === 'FIXED'
        ? <MoneyText amount={v.discountValue} /> : <span>{v.discountValue}%{v.maxDiscount != null && <> · tối đa <MoneyText amount={v.maxDiscount} /></>}</span>}</div> },
      { key: 'min', header: 'Đơn tối thiểu', render: v => <MoneyText amount={v.minOrderSubtotal} /> },
      { key: 'usage', header: 'Lượt đã dùng / Giới hạn', render: v => <span>{v.usageCount} / {v.usageLimit ?? '∞'}<br /><small>Mỗi khách: {v.usageLimitPerUser ?? '∞'}</small></span> },
      { key: 'time', header: 'Hiệu lực (UTC+7)', render: v => <span>{formatWindow(v.startsAt)}<br />{formatWindow(v.endsAt)}</span> },
      { key: 'active', header: 'Trạng thái', render: v => <Badge tone={v.active ? 'emerald' : 'slate'}>{v.active ? 'Đang bật' : 'Tạm ngưng'}</Badge> },
      { key: 'actions', header: 'Thao tác', align: 'right', render: v => <div className="flex justify-end gap-2">
        <Button size="sm" variant="outline" disabled={busy} onClick={() => open(v)}>Sửa</Button>
        <Button size="sm" variant="outline" disabled={busy} onClick={() => active.mutate(v)}>{v.active ? 'Tắt' : 'Bật'}</Button>
      </div> },
    ]} />}
    <Modal open={modalOpen} onClose={() => { if (!save.isPending) setModalOpen(false) }} title={editing ? 'Sửa mã ' + editing.code : 'Tạo mã ưu đãi mới'}>
      <form className="space-y-4" onSubmit={submit} noValidate>
        {formError && <ErrorBanner message={formError} />}
        <fieldset disabled={save.isPending} className="space-y-4">
          <div className="grid gap-3 sm:grid-cols-2">
            {field('code', 'Mã voucher *', 'text', 'LAP300')}
            <div><label htmlFor="voucher-type" className="mb-1 block text-xs font-semibold text-slate-700">Loại giảm giá</label>
              <select id="voucher-type" value={form.discountType} className={inputStyle} onChange={e => change('discountType', e.target.value as DiscountType)}>
                <option value="FIXED">Giảm tiền cố định</option><option value="PERCENTAGE">Giảm theo phần trăm</option>
              </select>{fields.discountType && <p role="alert" className="text-xs text-rose-700">{fields.discountType}</p>}</div>
            {field('discountValue', form.discountType === 'FIXED' ? 'Tiền giảm (VND) *' : 'Phần trăm giảm (1–100) *', 'number')}
            {form.discountType === 'PERCENTAGE' && field('maxDiscount', 'Trần giảm (VND, có thể bỏ trống)', 'number')}
            {field('minOrderSubtotal', 'Đơn tối thiểu (VND) *', 'number')}
            {field('usageLimit', 'Tổng lượt (trống = không giới hạn)', 'number')}
            {field('usageLimitPerUser', 'Lượt mỗi khách (trống = không giới hạn)', 'number')}
            {field('startsAt', 'Bắt đầu (giờ Việt Nam) *', 'datetime-local')}
            {field('endsAt', 'Kết thúc (giờ Việt Nam) *', 'datetime-local')}
          </div>
          <label className="flex items-center gap-2 text-sm"><input type="checkbox" checked={form.active} onChange={e => change('active', e.target.checked)} /> Bật voucher</label>
          <div className="flex justify-end gap-2"><Button type="button" variant="outline" onClick={() => setModalOpen(false)}>Hủy</Button>
            <Button type="submit">{save.isPending ? 'Đang lưu…' : 'Lưu mã ưu đãi'}</Button></div>
        </fieldset>
      </form>
    </Modal>
  </div>
}
