import { keepPreviousData, useQuery, useQueryClient } from '@tanstack/react-query'
import { Plus } from 'lucide-react'
import { useState } from 'react'
import { isModuleMockEnabled } from '../../../shared/api/featureFlags'
import { useAuth } from '../../../shared/auth/AuthContext'
import { useStoreVersion } from '../../../shared/mock/useMockStore'
import { Badge, Button, DataTable, ErrorBanner, Modal, useToast } from '../../../shared/ui'
import { fetchAdminSuppliers, saveAdminSupplierAction, toggleAdminSupplierAction } from '../api'
import type { Supplier } from '../types'
import { formatApiError, inventoryQueryKeys, inventoryQueryScope } from '../viewModel'

export function AdminSuppliersPage() {
  const storeVersion = useStoreVersion()
  const isMock = isModuleMockEnabled('inventory')
  const scope = inventoryQueryScope(isMock, storeVersion)
  const queryClient = useQueryClient()
  const { user: admin } = useAuth()
  const { toast } = useToast()

  const [modalOpen, setModalOpen] = useState(false)
  const [editing, setEditing] = useState<Supplier | null>(null)
  const [code, setCode] = useState('')
  const [name, setName] = useState('')
  const [phone, setPhone] = useState('')
  const [email, setEmail] = useState('')
  const [address, setAddress] = useState('')
  const [error, setError] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const [togglingId, setTogglingId] = useState<number | null>(null)

  const suppliersQuery = useQuery({
    queryKey: inventoryQueryKeys.suppliers(scope),
    queryFn: fetchAdminSuppliers,
    placeholderData: keepPreviousData,
  })

  if (!admin) return null

  const suppliers = suppliersQuery.data ?? []

  const refreshSuppliers = () => {
    void queryClient.invalidateQueries({ queryKey: inventoryQueryKeys.allSuppliersRoot })
    void queryClient.invalidateQueries({ queryKey: inventoryQueryKeys.allMovementsRoot })
  }

  const openCreate = () => {
    setEditing(null)
    setCode('')
    setName('')
    setPhone('')
    setEmail('')
    setAddress('')
    setError('')
    setModalOpen(true)
  }

  const openEdit = (s: Supplier) => {
    setEditing(s)
    setCode(s.code)
    setName(s.name)
    setPhone(s.phone ?? '')
    setEmail(s.email ?? '')
    setAddress(s.address ?? '')
    setError('')
    setModalOpen(true)
  }

  const handleSave = async () => {
    if (submitting) return
    setError('')

    const trimmedCode = code.trim().toUpperCase()
    if (!trimmedCode) {
      setError('Mã nhà cung cấp không được để trống.')
      return
    }
    if (trimmedCode.length > 40) {
      setError('Mã nhà cung cấp tối đa 40 ký tự.')
      return
    }
    if (!name.trim()) {
      setError('Tên nhà cung cấp không được để trống.')
      return
    }
    if (phone.trim().length > 20) {
      setError('Số điện thoại tối đa 20 ký tự.')
      return
    }

    setSubmitting(true)
    try {
      await saveAdminSupplierAction(admin.id, {
        id: editing?.id,
        code: trimmedCode,
        name,
        phone,
        email,
        address,
        active: editing?.active ?? true,
      })
      setModalOpen(false)
      toast(editing ? `Đã cập nhật nhà cung cấp ${trimmedCode}.` : `Đã thêm nhà cung cấp ${trimmedCode}.`, 'success')
    } catch (err) {
      setError(formatApiError(err))
    } finally {
      setSubmitting(false)
      refreshSuppliers()
    }
  }

  const handleToggleActive = async (s: Supplier) => {
    if (togglingId !== null) return
    setTogglingId(s.id)
    try {
      const updated = await toggleAdminSupplierAction(admin.id, s.id, !s.active)
      toast(
        updated.active ? `Đã kích hoạt nhà cung cấp ${updated.code}.` : `Đã tạm ngưng nhà cung cấp ${updated.code}.`,
        'success',
      )
    } catch (err) {
      toast(formatApiError(err), 'error')
    } finally {
      setTogglingId(null)
      refreshSuppliers()
    }
  }

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-extrabold text-slate-900">Quản lý Nhà cung cấp</h1>
          <p className="mt-1 text-xs text-slate-500">
            Danh mục nhà cung cấp phục vụ nhập hàng trực tiếp theo lô (không theo dõi công nợ trong phạm vi 14 ngày).
          </p>
        </div>
        <Button onClick={openCreate}>
          <Plus size={16} /> Thêm nhà cung cấp
        </Button>
      </div>

      {suppliersQuery.error && (
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex-1">
            <ErrorBanner message={formatApiError(suppliersQuery.error)} />
          </div>
          <Button size="sm" variant="outline" onClick={() => void suppliersQuery.refetch()}>
            Thử lại
          </Button>
        </div>
      )}

      {suppliersQuery.isPending && suppliers.length === 0 ? (
        <p className="py-8 text-center text-xs text-slate-500">Đang tải danh sách nhà cung cấp...</p>
      ) : (
        <DataTable
          rows={suppliers}
          rowKey={s => s.id}
          columns={[
            {
              key: 'code',
              header: 'Mã NCC',
              render: s => <code className="font-code font-bold text-blue-700">{s.code}</code>,
            },
            {
              key: 'name',
              header: 'Tên nhà cung cấp',
              render: s => <span className="font-semibold text-slate-900">{s.name}</span>,
            },
            {
              key: 'contact',
              header: 'Liên hệ',
              render: s => (
                <div className="text-xs text-slate-600">
                  <p className="font-code">{s.phone ?? '—'}</p>
                  <p>{s.email ?? '—'}</p>
                  {s.address && <p className="text-slate-400">{s.address}</p>}
                </div>
              ),
            },
            {
              key: 'status',
              header: 'Trạng thái',
              render: s => <Badge tone={s.active ? 'emerald' : 'slate'}>{s.active ? 'Hoạt động' : 'Tạm ngưng'}</Badge>,
            },
            {
              key: 'action',
              header: 'Thao tác',
              align: 'right',
              render: s => (
                <div className="flex justify-end gap-2">
                  <Button size="sm" variant="outline" onClick={() => openEdit(s)}>
                    Sửa
                  </Button>
                  <Button
                    size="sm"
                    variant={s.active ? 'outline' : 'primary'}
                    disabled={togglingId === s.id}
                    onClick={() => void handleToggleActive(s)}
                  >
                    {togglingId === s.id ? 'Đang xử lý...' : s.active ? 'Tạm ngưng' : 'Kích hoạt'}
                  </Button>
                </div>
              ),
            },
          ]}
        />
      )}

      <Modal
        open={modalOpen}
        onClose={() => !submitting && setModalOpen(false)}
        title={editing ? `Sửa NCC ${editing.code}` : 'Thêm nhà cung cấp'}
      >
        <div className="space-y-3 text-xs">
          {error && <ErrorBanner message={error} onDismiss={() => setError('')} />}
          <div>
            <label className="mb-1 block font-semibold">Mã nhà cung cấp *</label>
            <input
              value={code}
              maxLength={40}
              disabled={submitting}
              onChange={e => setCode(e.target.value.toUpperCase())}
              placeholder="NCC-ASUS"
              className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm uppercase disabled:bg-slate-100"
            />
          </div>
          <div>
            <label className="mb-1 block font-semibold">Tên nhà cung cấp *</label>
            <input
              value={name}
              disabled={submitting}
              onChange={e => setName(e.target.value)}
              className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100"
            />
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="mb-1 block font-semibold">Điện thoại</label>
              <input
                value={phone}
                maxLength={20}
                disabled={submitting}
                onChange={e => setPhone(e.target.value)}
                className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100"
              />
            </div>
            <div>
              <label className="mb-1 block font-semibold">Email</label>
              <input
                value={email}
                disabled={submitting}
                onChange={e => setEmail(e.target.value)}
                className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100"
              />
            </div>
          </div>
          <div>
            <label className="mb-1 block font-semibold">Địa chỉ</label>
            <input
              value={address}
              disabled={submitting}
              onChange={e => setAddress(e.target.value)}
              placeholder="Số nhà, đường, quận/huyện, tỉnh/TP"
              className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100"
            />
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <Button variant="outline" disabled={submitting} onClick={() => setModalOpen(false)}>
              Hủy
            </Button>
            <Button disabled={submitting} onClick={() => void handleSave()}>
              {submitting ? 'Đang lưu...' : 'Lưu'}
            </Button>
          </div>
        </div>
      </Modal>
    </div>
  )
}
