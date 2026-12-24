import type { RouteObject } from 'react-router-dom'
import { RequireAuth } from '../../shared/auth/RouteGuards'
import { AdminUsersPage } from './pages/AdminUsersPage'
import { ProfilePage } from './pages/ProfilePage'

// TV1 · Giao diện / Hồ sơ và quản lý người dùng
export const userRoutes: RouteObject[] = [
  {
    path: '/profile',
    element: (
      <RequireAuth>
        <ProfilePage />
      </RequireAuth>
    ),
  },
  {
    path: '/admin/users',
    element: <AdminUsersPage />,
  },
]
