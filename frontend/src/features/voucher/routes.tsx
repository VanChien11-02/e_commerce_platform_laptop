import { TicketPercent } from 'lucide-react'
import { FeaturePage, type FeatureRoute } from '../../shared/components/FeaturePage'

// TV1 · Giao diện / TV2 · Điều kiện và lượt dùng voucher
export const voucherRoutes: FeatureRoute[] = [
  {
    path: '/admin/vouchers',
    element: <FeaturePage title="Voucher" module="voucher" />,
    handle: { title: 'Voucher', icon: TicketPercent },
  },
]
