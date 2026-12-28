import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Search } from 'lucide-react'
import { useState } from 'react'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { useAuth } from '../../../shared/auth/AuthContext'
import { Badge, Button, DataTable, ErrorBanner, Modal, useToast } from '../../../shared/ui'
import { formatDateVN } from '../../../shared/utils/format'
import { getAdminUser, listAdminUsers, setUserDeleted } from '../api'
import type { AdminUser, UserStatus } from '../types'

const filters = [
  ['ACTIVE', 'Đang hoạt động'],
  ['DELETED', 'Đã ngừng'],
  ['ALL', 'Tất cả'],
] as const

function UserDetails({ id }: { id: number }) {
  const { data, error } = useQuery({ queryKey: ['admin-users', 'detail', id], queryFn: () => getAdminUser(id) })
  if (error) return <ErrorBanner message={normalizeApiError(error).message} />
  if (!data) return <p>Đang tải thông tin…</p>
  return (
    <dl className="grid grid-cols-[auto_1fr] gap-x-5 gap-y-3 text-sm">
      {[
        ['Họ tên', data.fullName], ['Email', data.email], ['Điện thoại', data.phone],
        ['Địa chỉ', data.address], ['Vai trò', data.role], ['Ngày tạo', formatDateVN(data.createdAt)],
        ['Trạng thái', data.deletedAt ? 'Đã ngừng từ ' + formatDateVN(data.deletedAt) : 'Đang hoạt động'],
      ].map(([label, value]) => (
        <div key={label} className="contents">
          <dt className="text-slate-500">{label}</dt>
          <dd className="break-words font-semibold">{value || '—'}</dd>
        </div>
      ))}
    </dl>
  )
}

export function AdminUsersPage() {
  const { user } = useAuth()
  const { toast } = useToast()
  const cache = useQueryClient()
  const [q, setQuery] = useState('')
  const [status, setStatus] = useState<UserStatus>('ACTIVE')
  const [page, setPage] = useState(0)
  const [detailId, setDetailId] = useState<number>()
  const [target, setTarget] = useState<AdminUser>()
  const params = { q: q.trim(), status, page, size: 10 }
  const { data, isLoading, error } = useQuery({
    queryKey: ['admin-users', user?.id, params],
    queryFn: () => listAdminUsers(params),
  })
  const action = useMutation({
    networkMode: 'always',
    retry: false,
    mutationFn: (account: AdminUser) => setUserDeleted(user!.id, account.id, !account.deletedAt),
    onSuccess: (_, account) => {
      setTarget(undefined)
      toast(account.deletedAt ? 'Đã khôi phục tài khoản.' : 'Đã ngừng hoạt động tài khoản.', 'success')
      if (page > 0 && data?.items.length === 1 && status !== 'ALL') setPage(page - 1)
      return cache.invalidateQueries({ queryKey: ['admin-users'] })
    },
  })

  return (
    <div className="space-y-5">
      <div>
        <h1 className="text-xl font-extrabold text-slate-900">Quản lý tài khoản người dùng</h1>
        <p className="mt-1 text-xs text-slate-500">Chỉ có thể ngừng hoạt động hoặc khôi phục tài khoản khách hàng.</p>
      </div>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="relative min-w-[220px] max-w-md flex-1">
          <Search size={15} className="pointer-events-none absolute top-3 left-3 text-slate-400" />
          <input
            value={q}
            onChange={e => { setQuery(e.target.value); setPage(0) }}
            placeholder="Tìm theo tên hoặc email"
            aria-label="Tìm theo tên hoặc email"
            className="w-full rounded-xl border border-slate-300 bg-white py-2 pr-3 pl-9 text-sm focus:border-blue-500 focus:outline-none"
          />
        </div>
        <div className="flex flex-wrap gap-1.5">
          {filters.map(([key, label]) => (
            <Button key={key} size="sm" variant={status === key ? 'primary' : 'outline'}
              onClick={() => { setStatus(key); setPage(0) }}>{label}</Button>
          ))}
        </div>
      </div>

      {error && <ErrorBanner message={normalizeApiError(error).message} />}
      {isLoading && <p role="status">Đang tải danh sách…</p>}
      {data && <>
        <DataTable
          rows={data.items}
          rowKey={u => u.id}
          columns={[
            {
              key: 'user', header: 'Người dùng',
              render: u => <div>
                <p className="font-semibold text-slate-900">{u.fullName}</p>
                <p className="text-xs text-slate-500">{u.email}</p>
              </div>,
            },
            { key: 'role', header: 'Vai trò', render: u => <Badge tone={u.role === 'ADMIN' ? 'blue' : 'slate'}>{u.role}</Badge> },
            { key: 'status', header: 'Trạng thái', render: u =>
              <Badge tone={u.deletedAt ? 'rose' : 'emerald'}>{u.deletedAt ? 'Đã ngừng' : 'Đang hoạt động'}</Badge> },
            { key: 'created', header: 'Ngày tạo', render: u => formatDateVN(u.createdAt) },
            {
              key: 'action', header: 'Thao tác', align: 'right',
              render: u => (
                <div className="flex justify-end gap-2">
                  <Button size="sm" variant="outline" onClick={() => setDetailId(u.id)}>Chi tiết</Button>
                  {u.role === 'CUSTOMER' && (
                    <Button size="sm" variant={u.deletedAt ? 'primary' : 'outline'} disabled={action.isPending}
                      onClick={() => { action.reset(); setTarget(u) }}>
                      {u.deletedAt ? 'Khôi phục' : 'Ngừng hoạt động'}
                    </Button>
                  )}
                </div>
              ),
            },
          ]}
        />
        <div className="flex flex-wrap items-center justify-end gap-3 text-sm text-slate-600">
          <span>{data.totalElements} tài khoản · Trang {page + 1}/{Math.max(1, data.totalPages)}</span>
          <Button size="sm" variant="outline" disabled={!page} onClick={() => setPage(page - 1)}>Trước</Button>
          <Button size="sm" variant="outline" disabled={page + 1 >= data.totalPages} onClick={() => setPage(page + 1)}>Sau</Button>
        </div>
      </>}
      <Modal open={!!detailId} title="Chi tiết tài khoản" onClose={() => setDetailId(undefined)}>
        {detailId && <UserDetails id={detailId} />}
      </Modal>
      <Modal open={!!target} title={target?.deletedAt ? 'Khôi phục tài khoản' : 'Ngừng hoạt động tài khoản'}
        onClose={() => { if (!action.isPending) setTarget(undefined) }}>
        {target && <div className="space-y-4 text-sm">
          <p>{target.fullName} · {target.email}</p>
          <p>{target.deletedAt ? 'Khách hàng có thể đăng nhập lại. Các phiên cũ vẫn hết hiệu lực.' : 'Khách hàng sẽ bị đăng xuất trên mọi thiết bị.'}</p>
          {action.error && <ErrorBanner message={normalizeApiError(action.error).message} />}
          <div className="flex justify-end gap-2">
            <Button variant="outline" disabled={action.isPending} onClick={() => setTarget(undefined)}>Hủy</Button>
            <Button disabled={action.isPending} onClick={() => action.mutate(target)}>Xác nhận</Button>
          </div>
        </div>}
      </Modal>
    </div>
  )
}
