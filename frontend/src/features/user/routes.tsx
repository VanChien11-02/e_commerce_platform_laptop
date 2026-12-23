import { CircleUserRound, Users } from 'lucide-react'
import { FeaturePage, type FeatureRoute } from '../../shared/components/FeaturePage'

// TV1 · Giao diện / TV1 · Hồ sơ và quản lý người dùng
export const userRoutes: FeatureRoute[] = [
  {
    path: '/profile',
    element: <FeaturePage title="Hồ sơ" module="user" />,
    handle: { title: 'Hồ sơ', icon: CircleUserRound },
  },
  {
    path: '/admin/users',
    element: <FeaturePage title="Tài khoản" module="user" />,
    handle: { title: 'Tài khoản', icon: Users },
  },
]
