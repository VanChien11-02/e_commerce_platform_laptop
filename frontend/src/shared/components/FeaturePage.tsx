import type { LucideIcon } from 'lucide-react'
import { ArrowLeft } from 'lucide-react'
import { Link, useLocation } from 'react-router-dom'
import type { ReactElement } from 'react'

export interface FeatureRoute {
  path: string
  element: ReactElement
  handle: { title: string; icon: LucideIcon }
}

// TV1 thay từng trang khung bằng màn hình thật trong features/<module>/.
export function FeaturePage({ title, module }: { title: string; module: string }) {
  const admin = useLocation().pathname.startsWith('/admin/')
  return (
    <section className="rounded-3xl border border-slate-200 bg-white px-7 py-10 md:px-12">
      <Link className="inline-flex items-center gap-2 text-sm text-blue-700" to={admin ? '/admin' : '/'}>
        <ArrowLeft size={16} /> {admin ? 'Quản trị' : 'Cửa hàng'}
      </Link>
      <h1 className="mt-7 text-3xl font-bold">{title}</h1>
      <p className="mt-4 text-slate-600">Trang đang được phát triển.</p>
      <code className="mt-6 block break-all text-sm text-slate-500">src/features/{module}/</code>
    </section>
  )
}
