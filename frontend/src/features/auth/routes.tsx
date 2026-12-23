import { LogIn, UserPlus } from 'lucide-react'
import { FeaturePage, type FeatureRoute } from '../../shared/components/FeaturePage'

// TV1 · Giao diện / TV1 · Xác thực và đăng ký
export const authRoutes: FeatureRoute[] = [
  {
    path: '/login',
    element: <FeaturePage title="Đăng nhập" module="auth" />,
    handle: { title: 'Đăng nhập', icon: LogIn },
  },
  {
    path: '/register',
    element: <FeaturePage title="Đăng ký" module="auth" />,
    handle: { title: 'Đăng ký', icon: UserPlus },
  },
]
