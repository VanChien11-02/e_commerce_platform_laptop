import { Plus } from 'lucide-react'
import { useState } from 'react'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { useAuth } from '../../../shared/auth/AuthContext'
import { mockStore } from '../../../shared/mock/mockStore'
import { useStoreVersion } from '../../../shared/mock/useMockStore'
import { Badge, Button, DataTable, ErrorBanner, Modal, MoneyText, useToast } from '../../../shared/ui'
import { formatDateVN } from '../../../shared/utils/format'
import { saveAdminVoucher, toggleAdminVoucherActive } from '../api'
import type { DiscountType, Voucher } from '../types'

export function AdminVouchersPage() {
  useStoreVersion()
  const { user: admin } = useAuth()
  const { toast } = useToast()
  const [modalOpen, setModalOpen] = useState(false)
  const [editing, setEditing] = useState<Voucher | null>(null)
  const [error, setError] = useState('')

  const [code, setCode] = useState('')
  const [title, setTitle] = useState('')
  const [discountType, setDiscountType] = useState<DiscountType>('FIXED')
  const [discountValue, setDiscountValue] = useState(300_000)
  const [maxDiscount, setMaxDiscount] = useState<string>('')
  const [minOrderSubtotal, setMinOrderSubtotal] = useState(15_000_000)
  const [usageLimit, setUsageLimit] = useState<string>('50')
  const [usageLimitPerUser, setUsageLimitPerUser] = useState<string>('2')

  const vouchers = mockStore.getState().vouchers

  const openCreate = () => {
    setEditing(null)
    setCode('')
    setTitle('')
    setDiscountType('FIXED')
    setDiscountValue(300_000)
    setMaxDiscount('')
    setMinOrderSubtotal(15_000_000)
    setUsageLimit('50')
    setUsageLimitPerUser('2')
    setError('')
    setModalOpen(true)
  }

  const openEdit = (v: Voucher) => {
    setEditing(v)
    setCode(v.code)
    setTitle(v.title)
    setDiscountType(v.discountType)
    setDiscountValue(v.discountValue)
    setMaxDiscount(v.maxDiscount ? String(v.maxDiscount) : '')
    setMinOrderSubtotal(v.minOrderSubtotal)
    setUsageLimit(v.usageLimit ? String(v.usageLimit) : '')
    setUsageLimitPerUser(v.usageLimitPerUser ? String(v.usageLimitPerUser) : '')
    setError('')
    setModalOpen(true)
  }

  const handleSave = async () => {
    if (!admin) return
    setError('')
    try {
      await saveAdminVoucher(admin.id, {
        id: editing?.id,
        code,
        title: title || `Mã ưu đãi ${code}`,
        discountType,
        discountValue: Number(discountValue),
        maxDiscount: discountType === 'PERCENTAGE' && maxDiscount ? Number(maxDiscount) : null,
        minOrderSubtotal: Number(minOrderSubtotal),
        usageLimit: usageLimit ? Number(usageLimit) : null,
        usageLimitPerUser: usageLimitPerUser ? Number(usageLimitPerUser) : null,
        startsAt: editing?.startsAt ?? '2026-01-01T00:00:00+07:00',
        endsAt: editing?.endsAt ?? '2026-12-31T23:59:59+07:00',
        active: editing?.active ?? true,
      })
      setModalOpen(false)
      toast(editing ? `Đã cập nhật mã ${code}.` : `Đã tạo mã ưu đãi ${code}.`, 'success')
    } catch (err) {
      setError(normalizeApiError(err).message)
    }
  }

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-extrabold text-slate-900">Quản lý Voucher ưu đãi</h1>
          <p className="mt-1 text-xs text-slate-500">
            Hỗ trợ giảm cố định (FIXED) hoặc theo phần trăm có trần (PERCENTAGE), giới hạn lượt toàn mã và theo từng khách.
          </p>
        </div>
        <Button onClick={openCreate}>
          <Plus size={16} /> Tạo mã mới
        </Button>
      </div>

      <DataTable
        rows={vouchers}
        rowKey={v => v.id}
        columns={[
          {
            key: 'code',
            header: 'Mã & Mô tả',
            render: v => (
              <div>
                <code className="font-code text-sm font-black text-blue-700">{v.code}</code>
                <p className="text-xs text-slate-500">{v.title}</p>
              </div>
            ),
          },
          {
            key: 'discount',
            header: 'Mức giảm',
            render: v =>
              v.discountType === 'FIXED' ? (
                <MoneyText amount={v.discountValue} className="text-slate-900" />
              ) : (
                <span className="text-xs font-bold text-slate-900">
                  {v.discountValue}% {v.maxDiscount ? `(trần ${v.maxDiscount.toLocaleString('vi-VN')} đ)` : ''}
                </span>
              ),
          },
          {
            key: 'min',
            header: 'Đơn tối thiểu',
            align: 'right',
            render: v => <MoneyText amount={v.minOrderSubtotal} className="text-xs text-slate-700" />,
          },
          {
            key: 'usage',
            header: 'Lượt đã dùng / Giới hạn',
            align: 'center',
            render: v => {
              const used = mockStore.countVoucherUsage(v.id)
              return (
                <span className="font-code text-xs font-bold">
                  {used} / {v.usageLimit ?? '∞'} (khách: {v.usageLimitPerUser ?? '∞'})
                </span>
              )
            },
          },
          {
            key: 'window',
            header: 'Hiệu lực',
            render: v => (
              <span className="text-xs text-slate-500">
                {formatDateVN(v.startsAt)} – {formatDateVN(v.endsAt)}
              </span>
            ),
          },
          {
            key: 'status',
            header: 'Trạng thái',
            render: v => <Badge tone={v.active ? 'emerald' : 'slate'}>{v.active ? 'Đang bật' : 'Tạm ngưng'}</Badge>,
          },
          {
            key: 'actions',
            header: 'Thao tác',
            align: 'right',
            render: v => (
              <div className="flex justify-end gap-2">
                <Button size="sm" variant="outline" onClick={() => openEdit(v)}>
                  Sửa
                </Button>
                <Button
                  size="sm"
                  variant={v.active ? 'outline' : 'primary'}
                  onClick={() => admin && void toggleAdminVoucherActive(admin.id, v.id)}
                >
                  {v.active ? 'Tắt' : 'Bật'}
                </Button>
              </div>
            ),
          },
        ]}
      />

      <Modal open={modalOpen} onClose={() => setModalOpen(false)} title={editing ? `Sửa mã ${editing.code}` : 'Tạo mã ưu đãi mới'}>
        <div className="space-y-3 text-sm">
          {error && <ErrorBanner message={error} onDismiss={() => setError('')} />}
          <div className="grid gap-3 sm:grid-cols-2">
            <div>
              <label className="mb-1 block text-xs font-semibold text-slate-700">Mã voucher *</label>
              <input
                value={code}
                onChange={e => setCode(e.target.value.toUpperCase())}
                placeholder="LAP500"
                className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm uppercase"
              />
            </div>
            <div>
              <label className="mb-1 block text-xs font-semibold text-slate-700">Loại giảm giá</label>
              <select
                value={discountType}
                onChange={e => setDiscountType(e.target.value as DiscountType)}
                className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
              >
                <option value="FIXED">Giảm số tiền cố định (FIXED)</option>
                <option value="PERCENTAGE">Giảm theo phần trăm (PERCENTAGE)</option>
              </select>
            </div>
          </div>
          <div>
            <label className="mb-1 block text-xs font-semibold text-slate-700">Mô tả chương trình</label>
            <input
              value={title}
              onChange={e => setTitle(e.target.value)}
              placeholder="Ưu đãi cuối tuần..."
              className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
            />
          </div>
          <div className="grid gap-3 sm:grid-cols-2">
            <div>
              <label className="mb-1 block text-xs font-semibold text-slate-700">
                {discountType === 'FIXED' ? 'Số tiền giảm (VND)' : 'Phần trăm giảm (1–100)'}
              </label>
              <input
                type="number"
                value={discountValue}
                onChange={e => setDiscountValue(Number(e.target.value))}
                className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
              />
            </div>
            {discountType === 'PERCENTAGE' && (
              <div>
                <label className="mb-1 block text-xs font-semibold text-slate-700">Trần giảm tối đa (VND)</label>
                <input
                  type="number"
                  value={maxDiscount}
                  onChange={e => setMaxDiscount(e.target.value)}
                  placeholder="500000"
                  className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
                />
              </div>
            )}
            <div>
              <label className="mb-1 block text-xs font-semibold text-slate-700">Đơn tối thiểu (VND)</label>
              <input
                type="number"
                value={minOrderSubtotal}
                onChange={e => setMinOrderSubtotal(Number(e.target.value))}
                className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
              />
            </div>
            <div>
              <label className="mb-1 block text-xs font-semibold text-slate-700">Tổng lượt / Lượt mỗi khách</label>
              <div className="grid grid-cols-2 gap-2">
                <input
                  type="number"
                  value={usageLimit}
                  onChange={e => setUsageLimit(e.target.value)}
                  placeholder="Tổng"
                  className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
                />
                <input
                  type="number"
                  value={usageLimitPerUser}
                  onChange={e => setUsageLimitPerUser(e.target.value)}
                  placeholder="Khách"
                  className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
                />
              </div>
            </div>
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <Button variant="outline" onClick={() => setModalOpen(false)}>
              Hủy
            </Button>
            <Button onClick={() => void handleSave()}>Lưu mã ưu đãi</Button>
          </div>
        </div>
      </Modal>
    </div>
  )
}
