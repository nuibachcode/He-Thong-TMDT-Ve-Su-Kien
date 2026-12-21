import { useMutation } from '@tanstack/react-query'
import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useAuth } from '../features/auth/auth-context'
import { becomeOrganizer, changePassword, getErrorMessage, updateProfile } from '../lib/api'
import { roleLabel } from '../lib/labels'

export default function Profile() {
  const { user, setAuth, refresh } = useAuth()
  // null means "not edited": show the stored value, which may arrive after the first render.
  const [editedFullName, setFullName] = useState<string | null>(null)
  const [editedPhone, setPhone] = useState<string | null>(null)
  const fullName = editedFullName ?? user?.fullName ?? ''
  const phone = editedPhone ?? user?.phone ?? ''
  const [currentPassword, setCurrentPassword] = useState('')
  const [newPassword, setNewPassword] = useState('')
  const [message, setMessage] = useState('')
  const [error, setError] = useState('')

  const saveProfile = useMutation({
    mutationFn: () => updateProfile({ fullName, phone }),
    onSuccess: async () => {
      await refresh()
      setMessage('Đã cập nhật thông tin cá nhân.')
      setError('')
    },
    onError: (err) => setError(getErrorMessage(err)),
  })

  const savePassword = useMutation({
    mutationFn: () => changePassword({ currentPassword, newPassword }),
    onSuccess: () => {
      setCurrentPassword('')
      setNewPassword('')
      setMessage('Đã đổi mật khẩu thành công.')
      setError('')
    },
    onError: (err) => setError(getErrorMessage(err)),
  })

  const upgrade = useMutation({
    mutationFn: becomeOrganizer,
    onSuccess: (auth) => {
      setAuth(auth)
      setMessage('Tài khoản đã được kích hoạt quyền Nhà tổ chức.')
      setError('')
    },
    onError: (err) => setError(getErrorMessage(err)),
  })

  if (!user) {
    return (
      <div className="mx-auto max-w-xl px-4 py-16 text-center">
        <p className="text-slate-600">Bạn cần đăng nhập để xem hồ sơ cá nhân.</p>
        <Link to="/login" className="mt-4 inline-block rounded-lg bg-brand-600 px-4 py-2 text-sm font-semibold text-white">
          Đăng nhập
        </Link>
      </div>
    )
  }

  return (
    <div className="mx-auto max-w-3xl space-y-6 px-4 py-10">
      <div>
        <h1 className="text-2xl font-bold text-slate-900">Hồ sơ cá nhân</h1>
        <p className="mt-1 text-sm text-slate-600">
          {user.email} · Loại tài khoản: <strong>{roleLabel(user.role)}</strong>
        </p>
      </div>

      {message && <p className="rounded-lg bg-emerald-50 p-3 text-sm text-emerald-800">{message}</p>}
      {error && <p className="rounded-lg bg-rose-50 p-3 text-sm text-rose-700">{error}</p>}

      <section className="rounded-2xl border border-slate-200 bg-white p-6">
        <h2 className="font-semibold text-slate-900">Thông tin tài khoản</h2>
        <div className="mt-4 grid gap-3 sm:grid-cols-2">
          <div>
            <label className="block text-xs text-slate-500">Họ và tên</label>
            <input
              value={fullName}
              maxLength={120}
              onChange={(e) => setFullName(e.target.value)}
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
            />
          </div>
          <div>
            <label className="block text-xs text-slate-500">Số điện thoại</label>
            <input
              value={phone}
              maxLength={20}
              onChange={(e) => setPhone(e.target.value)}
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
            />
          </div>
        </div>
        <button
          onClick={() => saveProfile.mutate()}
          disabled={saveProfile.isPending || !fullName.trim()}
          className="mt-4 rounded-lg bg-brand-600 px-4 py-2 text-sm font-semibold text-white disabled:opacity-60"
        >
          {saveProfile.isPending ? 'Đang lưu...' : 'Lưu thông tin'}
        </button>
      </section>

      <section className="rounded-2xl border border-slate-200 bg-white p-6">
        <h2 className="font-semibold text-slate-900">Đổi mật khẩu</h2>
        <div className="mt-4 grid gap-3 sm:grid-cols-2">
          <div>
            <label className="block text-xs text-slate-500">Mật khẩu hiện tại</label>
            <input
              type="password"
              value={currentPassword}
              onChange={(e) => setCurrentPassword(e.target.value)}
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
            />
          </div>
          <div>
            <label className="block text-xs text-slate-500">Mật khẩu mới (tối thiểu 8 ký tự)</label>
            <input
              type="password"
              value={newPassword}
              onChange={(e) => setNewPassword(e.target.value)}
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
            />
          </div>
        </div>
        <button
          onClick={() => savePassword.mutate()}
          disabled={savePassword.isPending || !currentPassword || newPassword.length < 8}
          className="mt-4 rounded-lg border border-slate-300 px-4 py-2 text-sm font-semibold text-slate-800 hover:bg-slate-50 disabled:opacity-60"
        >
          {savePassword.isPending ? 'Đang đổi...' : 'Đổi mật khẩu'}
        </button>
      </section>

      {user.role === 'CUSTOMER' && (
        <section className="rounded-2xl border border-brand-100 bg-brand-50 p-6">
          <h2 className="font-semibold text-brand-900">Trở thành Nhà tổ chức</h2>
          <p className="mt-1 text-sm text-brand-800">
            Kích hoạt quyền Nhà tổ chức để tự đăng bán sự kiện, tour du lịch, theo dõi doanh thu và soát vé QR.
          </p>
          <button
            onClick={() => upgrade.mutate()}
            disabled={upgrade.isPending}
            className="mt-4 rounded-lg bg-brand-600 px-4 py-2 text-sm font-semibold text-white"
          >
            {upgrade.isPending ? 'Đang kích hoạt...' : 'Kích hoạt quyền Nhà tổ chức'}
          </button>
        </section>
      )}
    </div>
  )
}
