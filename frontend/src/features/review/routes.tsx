import type { RouteObject } from 'react-router-dom'
import { RequireCustomer } from '../../shared/auth/RouteGuards'
import { AdminReviewsPage } from './pages/AdminReviewsPage'
import { ReviewPage } from './pages/ReviewPage'

// TV1 · Giao diện / TV3 · Đánh giá theo dòng đơn đã giao & kiểm duyệt admin
export const reviewRoutes: RouteObject[] = [
  {
    path: '/orders/:id/review',
    element: (
      <RequireCustomer feature="orderReview">
        <ReviewPage />
      </RequireCustomer>
    ),
  },
  {
    path: '/admin/reviews',
    element: <AdminReviewsPage />,
  },
]
