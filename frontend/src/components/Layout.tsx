import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom'
import { useEffect, useRef, useState } from 'react'
import { useAuth } from '../features/auth/auth-context'
import { useConfirm } from '../lib/confirm-context'
import { roleLabel } from '../lib/labels'
import ChatBubble from './ChatBubble'

// Set at image build time from the git commit (scripts/deploy.ps1 passes APP_VERSION).
const APP_VERSION = import.meta.env.VITE_APP_VERSION || 'dev'
const YEAR = new Date().getFullYear()

export default function Layout() {
  const { user, logout, revalidate } = useAuth()
  const { pathname } = useLocation()
  const lastPathname = useRef(pathname)
  const navigate = useNavigate()
  const [open, setOpen] = useState(false)
  const { confirm } = useConfirm()

  // Public APIs treat a locked account as a guest, so check the session on navigation.
  // The first page load is already covered by AuthProvider.
  useEffect(() => {
    if (lastPathname.current === pathname) return
    lastPathname.current = pathname
    void revalidate()
  }, [pathname, revalidate])

  // Each role sees only what it can use: customers buy, organizers sell, admins run the platform.
  const navItems = [
    { to: '/', label: 'Trang chủ', end: true },
    { to: '/events', label: 'Sự kiện' },
    { to: '/tours', label: 'Tour du lịch' },
    { to: '/chat', label: 'Trợ lý AI' },
    ...(user?.role === 'CUSTOMER' ? [{ to: '/tickets', label: 'Vé của tôi' }] : []),
    ...(user?.role === 'ORGANIZER' ? [{ to: '/organizer', label: 'Kênh nhà tổ chức' }] : []),
    ...(user?.role === 'ADMIN' ? [{ to: '/admin', label: 'Quản trị' }] : []),
  ]

  const handleLogout = async () => {
    setOpen(false)
    const ok = await confirm({
      title: 'Đăng xuất khỏi TicketGo?',
      message: 'Bạn sẽ cần đăng nhập lại để xem vé, trò chuyện với trợ lý AI hoặc quản lý tài khoản.',
      confirmLabel: 'Đăng xuất',
      cancelLabel: 'Ở lại',
    })
    if (!ok) return
    logout()
    navigate('/')
  }

  return (
    <div className="flex min-h-screen flex-col">
      <header className="sticky top-0 z-20 border-b border-slate-200 bg-white/90 backdrop-blur">
        <div className="mx-auto flex h-16 max-w-6xl items-center gap-4 px-4">
          <Link to="/" className="flex items-center gap-2 text-lg font-bold text-slate-900">
            <span className="grid size-9 place-items-center rounded-xl bg-brand-600 text-white">T</span>
            <span>Ticket<span className="text-brand-600">Go</span></span>
          </Link>

          <nav className="hidden gap-1 lg:flex">
            {navItems.map((item) => (
              <NavLink
                key={item.to}
                to={item.to}
                end={item.end}
                className={({ isActive }) =>
                  `rounded-lg px-3 py-2 text-sm font-medium transition ${
                    isActive ? 'bg-brand-50 text-brand-700' : 'text-slate-600 hover:bg-slate-100'
                  }`
                }
              >
                {item.label}
              </NavLink>
            ))}
          </nav>

          <div className="ml-auto hidden items-center gap-2 lg:flex">
            {user ? (
              <>
                <Link to="/profile" className="text-sm text-slate-600 hover:text-brand-700">
                  <strong className="text-slate-900">{user.fullName}</strong>
                  {user.role !== 'CUSTOMER' && (
                    <span className="ml-1 rounded bg-slate-100 px-1.5 py-0.5 text-[10px] font-semibold text-slate-600">
                      {roleLabel(user.role)}
                    </span>
                  )}
                </Link>
                <button
                  onClick={handleLogout}
                  className="rounded-lg border border-slate-300 px-3 py-2 text-sm font-medium text-slate-700 hover:bg-slate-100"
                >
                  Đăng xuất
                </button>
              </>
            ) : (
              <>
                <Link to="/login" className="rounded-lg px-3 py-2 text-sm font-medium text-slate-700 hover:bg-slate-100">
                  Đăng nhập
                </Link>
                <Link
                  to="/register"
                  className="rounded-lg bg-brand-600 px-4 py-2 text-sm font-semibold text-white hover:bg-brand-700"
                >
                  Đăng ký
                </Link>
              </>
            )}
          </div>

          <button
            className="ml-auto rounded-lg p-2 text-slate-600 lg:hidden"
            onClick={() => setOpen((v) => !v)}
            aria-label="Mở menu"
          >
            ☰
          </button>
        </div>

        {open && (
          <div className="border-t border-slate-200 bg-white px-4 py-3 lg:hidden">
            <div className="flex flex-col gap-1">
              {navItems.map((item) => (
                <Link
                  key={item.to}
                  to={item.to}
                  onClick={() => setOpen(false)}
                  className="rounded-lg px-3 py-2 text-sm font-medium text-slate-700 hover:bg-slate-100"
                >
                  {item.label}
                </Link>
              ))}
              {user && (
                <Link
                  to="/profile"
                  onClick={() => setOpen(false)}
                  className="rounded-lg px-3 py-2 text-sm font-medium text-slate-700 hover:bg-slate-100"
                >
                  Tài khoản ({user.fullName})
                </Link>
              )}
              {user ? (
                <button
                  onClick={handleLogout}
                  className="rounded-lg px-3 py-2 text-left text-sm font-medium text-rose-600 hover:bg-rose-50"
                >
                  Đăng xuất
                </button>
              ) : (
                <Link
                  to="/login"
                  onClick={() => setOpen(false)}
                  className="rounded-lg px-3 py-2 text-sm font-medium text-brand-700 hover:bg-brand-50"
                >
                  Đăng nhập
                </Link>
              )}
            </div>
          </div>
        )}
      </header>

      <main className="flex-1">
        <Outlet />
      </main>

      <footer className="border-t border-slate-200 bg-white">
        <div className="mx-auto grid max-w-6xl gap-8 px-4 py-10 text-sm sm:grid-cols-2 lg:grid-cols-4">
          <div className="lg:col-span-2">
            <Link to="/" className="flex items-center gap-2 text-lg font-bold text-slate-900">
              <span className="grid size-8 place-items-center rounded-lg bg-brand-600 text-white">T</span>
              <span>Ticket<span className="text-brand-600">Go</span></span>
            </Link>
            <p className="mt-3 max-w-sm leading-relaxed text-slate-500">
              Đặt vé sự kiện và tour du lịch trong nước. Giữ chỗ tức thì, vé QR gửi ngay sau khi thanh toán.
            </p>
          </div>
          <div>
            <p className="font-semibold text-slate-900">Khám phá</p>
            <ul className="mt-3 space-y-2 text-slate-500">
              <li><Link to="/events" className="hover:text-brand-700">Sự kiện</Link></li>
              <li><Link to="/tours" className="hover:text-brand-700">Tour du lịch</Link></li>
              <li>
                <Link to={user ? '/profile#ban-hang' : '/register'} className="hover:text-brand-700">
                  Đăng bán cùng TicketGo
                </Link>
              </li>
            </ul>
          </div>
          <div>
            <p className="font-semibold text-slate-900">Hỗ trợ</p>
            <ul className="mt-3 space-y-2 text-slate-500">
              <li><Link to="/chat" className="hover:text-brand-700">Trợ lý AI 24/7</Link></li>
              {(!user || user.role === 'CUSTOMER') && (
                <li><Link to="/tickets" className="hover:text-brand-700">Tra cứu vé của tôi</Link></li>
              )}
              <li><Link to="/chat?q=Chính sách hủy đơn" className="hover:text-brand-700">Chính sách hủy đơn</Link></li>
            </ul>
          </div>
        </div>
        <div className="border-t border-slate-100">
          <div className="mx-auto flex max-w-6xl flex-wrap items-center justify-between gap-2 px-4 py-4 text-xs text-slate-400">
            <p>© {YEAR} TicketGo. Bảo lưu mọi quyền.</p>
            <p title="Mã phiên bản đang chạy">Phiên bản {APP_VERSION}</p>
          </div>
        </div>
      </footer>
      <ChatBubble key={user?.id ?? 'guest'} />
    </div>
  )
}
