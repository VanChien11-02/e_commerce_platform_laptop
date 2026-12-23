import { ArrowUpRight } from 'lucide-react'
import { Link } from 'react-router-dom'
import type { FeatureRoute } from '../shared/components/FeaturePage'

export function Workspace({ features, admin = false }: { features: FeatureRoute[]; admin?: boolean }) {
  const pages = features.filter(({ path }) => path.startsWith('/admin/') === admin && !path.includes(':'))
  return (
    <>
      <section className="hero relative isolate overflow-hidden rounded-3xl px-7 py-10 text-white sm:px-12 sm:py-14">
        <p className="text-xs font-semibold uppercase tracking-[.18em] text-blue-200">Bản phát triển</p>
        <h1 className="mt-4 text-3xl font-bold tracking-tight sm:text-4xl">{admin ? 'Quản trị cửa hàng' : 'Cửa hàng laptop'}</h1>
        <p className="mt-3 max-w-sm text-sm leading-6 text-blue-100">
          {admin ? 'Xem bố cục các trang quản trị với dữ liệu trống.' : 'Xem bố cục các trang dành cho khách hàng.'}
        </p>
        <div className="notebook" aria-hidden="true"><div /></div>
      </section>
      <h2 className="mt-9 mb-4 text-xl font-semibold">Các trang đang phát triển</h2>
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        {pages.map(({ path, handle: { title, icon: Icon } }) => (
          <Link key={path} to={path} className="group flex items-center gap-4 rounded-2xl border border-slate-200 bg-white p-5 transition hover:border-blue-400 hover:shadow-sm">
            <span className="rounded-xl bg-blue-50 p-3 text-blue-700"><Icon size={22} /></span>
            <div><h3 className="font-semibold">{title}</h3><code className="text-xs text-slate-500">{path}</code></div>
            <ArrowUpRight className="ml-auto text-slate-400 group-hover:text-blue-700" size={19} />
          </Link>
        ))}
      </div>
    </>
  )
}
