import { Plus } from 'lucide-react'
import { useState } from 'react'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { useAuth } from '../../../shared/auth/AuthContext'
import { mockStore } from '../../../shared/mock/mockStore'
import { useStoreVersion } from '../../../shared/mock/useMockStore'
import { Badge, Button, DataTable, ErrorBanner, Modal, useToast } from '../../../shared/ui'
import { saveAdminSupplierAction, toggleAdminSupplierAction } from '../api'
import type { Supplier } from '../types'

export function AdminSuppliersPage() {
  useStoreVersion()
  const { user: admin } = useAuth()
  const { toast } = useToast()
  const [modalOpen, setModalOpen] = useState(false)
  const [editing, setEditing] = useState<Supplier | null>(null)
  const [code, setCode] = useState('')
  const [name, setName] = useState('')
  const [phone, setPhone] = useState('')
  const [email, setEmail] = useState('')
  const [error, setError] = useState('')

  if (!admin) return null

  const suppliers = mockStore.getState().suppliers

  const openCreate = () => {
    setEditing(null)
    setCode('')
    setName('')
    setPhone('')
    setEmail('')
    setError('')
    setModalOpen(true)
  }

  const openEdit = (s: Supplier) => {
    setEditing(s)
    setCode(s.code)
    setName(s.name)
    setPhone(s.contactPhone)
    setEmail(s.contactEmail)
    setError('')
    setModalOpen(true)
  }

  const handleSave = async () => {
    setError('')
    try {
      await saveAdminSupplierAction(admin.id, {
        id: editing?.id,
        code,
        name,
        contactPhone: phone,
        contactEmail: email,
        active: editing?.active ?? true,
      })
      setModalOpen(false)
      toast(editing ? `Đã cập nhật nhà cung cấp ${code}.` : `Đã thêm nhà cung cấp ${code}.`, 'success')
    } catch (err) {
      setError(normalizeApiError(err).message)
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

      <DataTable
        rows={suppliers}
        rowKey={s => s.id}
        columns={[
          { key: 'code', header: 'Mã NCC', render: s => <code className="font-code font-bold text-blue-700">{s.code}</code> },
          { key: 'name', header: 'Tên nhà cung cấp', render: s => <span className="font-semibold text-slate-900">{s.name}</span> },
          {
            key: 'contact',
            header: 'Liên hệ',
            render: s => (
              <div className="text-xs text-slate-600">
                <p className="font-code">{s.contactPhone}</p>
                <p>{s.contactEmail}</p>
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
                <Button size="sm" variant="outline" onClick={() => openEdit(s)}>Sửa</Button>
                <Button
                  size="sm"
                  variant={s.active ? 'outline' : 'primary'}
                  onClick={() => void toggleAdminSupplierAction(admin.id, s.id)}
                >
                  {s.active ? 'Tạm ngưng' : 'Kích hoạt'}
                </Button>
              </div>
            ),
          },
        ]}
      />

      <Modal open={modalOpen} onClose={() => setModalOpen(false)} title={editing ? `Sửa NCC ${editing.code}` : 'Thêm nhà cung cấp'}>
        <div className="space-y-3 text-xs">
          {error && <ErrorBanner message={error} onDismiss={() => setError('')} />}
          <div>
            <label className="mb-1 block font-semibold">Mã nhà cung cấp *</label>
            <input value={code} onChange={e => setCode(e.target.value.toUpperCase())} placeholder="NCC-ASUS" className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm uppercase" />
          </div>
          <div>
            <label className="mb-1 block font-semibold">Tên nhà cung cấp *</label>
            <input value={name} onChange={e => setName(e.target.value)} className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm" />
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="mb-1 block font-semibold">Điện thoại</label>
              <input value={phone} onChange={e => setPhone(e.target.value)} className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm" />
            </div>
            <div>
              <label className="mb-1 block font-semibold">Email</label>
              <input value={email} onChange={e => setEmail(e.target.value)} className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm" />
            </div>
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <Button variant="outline" onClick={() => setModalOpen(false)}>Hủy</Button>
            <Button onClick={() => void handleSave()}>Lưu</Button>
          </div>
        </div>
      </Modal>
    </div>
  )
}
