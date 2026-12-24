import type { RouteObject } from 'react-router-dom'
import { AdminVouchersPage } from './pages/AdminVouchersPage'

// TV1 · Giao diện / TV2 · Điều kiện và lượt dùng voucher
export const voucherRoutes: RouteObject[] = [
  { path: '/admin/vouchers', element: <AdminVouchersPage /> },
]
