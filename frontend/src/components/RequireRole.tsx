import type { ReactNode } from 'react'
import { Link, Navigate, useLocation } from 'react-router-dom'
import { useAuth } from '../features/auth/auth-context'
import type { User } from '../lib/api'
import { roleLabel } from '../lib/labels'
import { homeFor } from '../lib/roles'

/**
 * Shows a page only to signed-in users with one of the given roles. The gateway enforces the
 * same rules on every API call; this guard only keeps people from landing on a page they cannot use.
 */
export default function RequireRole({ roles, children }: { roles?: User['role'][]; children: ReactNode }) {
  const { user, loading } = useAuth()
  const location = useLocation()

  if (loading) {
    return <p className="mx-auto max-w-6xl px-4 py-16 text-center text-sm text-slate-500">Đang tải...</p>
  }
  if (!user) {
    return <Navigate to="/login" replace state={{ from: location.pathname + location.search }} />
  }
  if (roles && !roles.includes(user.role)) {
    return (
      <div className="mx-auto max-w-lg px-4 py-20 text-center">
        <h1 className="text-xl font-bold text-slate-900">Trang này không dành cho tài khoản của bạn</h1>
        <p className="mt-2 text-sm text-slate-600">
          Bạn đang đăng nhập với vai trò <strong>{roleLabel(user.role)}</strong>. Trang này chỉ dành cho{' '}
          {roles.map((role) => roleLabel(role).toLowerCase()).join(' hoặc ')}.
        </p>
        <Link to={homeFor(user.role)} className="mt-6 inline-block rounded-lg bg-brand-600 px-4 py-2 text-sm font-semibold text-white hover:bg-brand-700">
          Về trang của tôi
        </Link>
      </div>
    )
  }
  return <>{children}</>
}
