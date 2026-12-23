import { QrCode } from 'lucide-react'
import { FeaturePage, type FeatureRoute } from '../../shared/components/FeaturePage'

// TV1 · Giao diện / TV4 · QR, đối soát và hoàn tiền
export const paymentRoutes: FeatureRoute[] = [
  {
    path: '/orders/:id/payment',
    element: <FeaturePage title="Thanh toán QR" module="payment" />,
    handle: { title: 'Thanh toán QR', icon: QrCode },
  },
  {
    path: '/admin/payments',
    element: <FeaturePage title="Đối soát QR" module="payment" />,
    handle: { title: 'Đối soát QR', icon: QrCode },
  },
]
