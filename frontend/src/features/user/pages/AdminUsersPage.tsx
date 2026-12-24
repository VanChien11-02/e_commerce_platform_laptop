import { Lock, Search, Unlock } from 'lucide-react'
import { useState } from 'react'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { useAuth } from '../../../shared/auth/AuthContext'
import { mockStore } from '../../../shared/mock/mockStore'
import { useStoreVersion } from '../../../shared/mock/useMockStore'
import type { User, UserRole } from '../../../shared/mock/types'
import { Badge, Button, DataTable, ErrorBanner, useToast } from '../../../shared/ui'
import { formatDateVN } from '../../../shared/utils/format'
import { toggleAdminUserActive } from '../api'

export function AdminUsersPage() {
  useStoreVersion()
  const { user: currentAdmin } = useAuth()
  const { toast } = useToast()
  const [query, setQuery] = useState('')
  const [roleFilter, setRoleFilter] = useState<'ALL' | UserRole>('ALL')
  const [error, setError] = useState('')

  const users = mockStore.getState().users.filter(u => {
    if (roleFilter !== 'ALL' && u.role !== roleFilter) return false
    if (query.trim()) {
      const q = query.trim().toLowerCase()
      return (
        u.fullName.toLowerCase().includes(q) ||
        u.email.toLowerCase().includes(q) ||
        u.phone.toLowerCase().includes(q)
      )
    }
    return true
  })

  const handleToggle = async (target: User) => {
    if (!currentAdmin) return
    setError('')
    try {
      const updated = await toggleAdminUserActive(currentAdmin.id, target.id)
      toast(
        updated.active ? `Đã mở khóa tài khoản ${updated.email}.` : `Đã khóa tài khoản ${updated.email}.`,
        'success',
      )
    } catch (err) {
      setError(normalizeApiError(err).message)
    }
  }

  return (
    <div className="space-y-5">
      <div>
        <h1 className="text-xl font-extrabold text-slate-900">Quản lý tài khoản người dùng</h1>
        <p className="mt-1 text-xs text-slate-500">
          Quản trị trạng thái hoạt động của tài khoản khách hàng và quản trị viên. Không thể tự khóa tài khoản đang đăng nhập.
        </p>
      </div>

      {error && <ErrorBanner message={error} onDismiss={() => setError('')} />}

      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="relative flex-1 min-w-[240px] max-w-md">
          <Search size={15} className="pointer-events-none absolute top-3 left-3 text-slate-400" />
          <input
            value={query}
            onChange={e => setQuery(e.target.value)}
            placeholder="Tìm theo tên, email, số điện thoại..."
            className="w-full rounded-xl border border-slate-300 bg-white py-2 pr-3 pl-9 text-sm focus:border-blue-500 focus:outline-none"
          />
        </div>
        <div className="flex gap-1.5">
          {(['ALL', 'CUSTOMER', 'ADMIN'] as const).map(r => (
            <Button
              key={r}
              size="sm"
              variant={roleFilter === r ? 'primary' : 'outline'}
              onClick={() => setRoleFilter(r)}
            >
              {r === 'ALL' ? 'Tất cả' : r}
            </Button>
          ))}
        </div>
      </div>

      <DataTable
        rows={users}
        rowKey={u => u.id}
        columns={[
          {
            key: 'user',
            header: 'Người dùng',
            render: u => (
              <div>
                <p className="font-semibold text-slate-900">{u.fullName}</p>
                <p className="text-xs text-slate-500">{u.email}</p>
              </div>
            ),
          },
          {
            key: 'phone',
            header: 'Liên hệ',
            render: u => (
              <div className="text-xs">
                <p className="font-code text-slate-800">{u.phone || '—'}</p>
                <p className="max-w-xs truncate text-slate-500">{u.address || 'Chưa có địa chỉ'}</p>
              </div>
            ),
          },
          {
            key: 'role',
            header: 'Vai trò',
            render: u => <Badge tone={u.role === 'ADMIN' ? 'blue' : 'slate'}>{u.role}</Badge>,
          },
          {
            key: 'status',
            header: 'Trạng thái',
            render: u => <Badge tone={u.active ? 'emerald' : 'rose'}>{u.active ? 'Đang hoạt động' : 'Đã khóa'}</Badge>,
          },
          {
            key: 'created',
            header: 'Ngày tạo',
            render: u => <span className="text-xs text-slate-500">{formatDateVN(u.createdAt)}</span>,
          },
          {
            key: 'action',
            header: 'Thao tác',
            align: 'right',
            render: u => {
              const isSelf = currentAdmin?.id === u.id
              return (
                <Button
                  size="sm"
                  variant={u.active ? 'outline' : 'primary'}
                  disabled={isSelf}
                  onClick={() => void handleToggle(u)}
                >
                  {u.active ? <Lock size={13} /> : <Unlock size={13} />}
                  {isSelf ? 'Đang dùng' : u.active ? 'Khóa' : 'Mở khóa'}
                </Button>
              )
            },
          },
        ]}
      />
    </div>
  )
}
