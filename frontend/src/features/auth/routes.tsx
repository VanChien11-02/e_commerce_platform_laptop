import type { RouteObject } from 'react-router-dom'
import { LoginPage } from './pages/LoginPage'
import { PasswordResetPage } from './pages/PasswordResetPage'
import { RegisterPage } from './pages/RegisterPage'

// TV1 · Giao diện & Xác thực / Đăng ký
export const authRoutes: RouteObject[] = [
  { path: '/login', element: <LoginPage /> },
  { path: '/forgot-password', element: <PasswordResetPage key="email" step="email" /> },
  { path: '/verify-otp', element: <PasswordResetPage key="otp" step="otp" /> },
  { path: '/reset-password', element: <PasswordResetPage key="password" step="password" /> },
  { path: '/register', element: <RegisterPage /> },
]
