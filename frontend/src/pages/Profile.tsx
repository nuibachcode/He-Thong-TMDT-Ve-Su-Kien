import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link } from 'react-router-dom'
import { StatusBadge, inputClass } from '../components/ui'
import { useAuth } from '../features/auth/auth-context'
import {
  changePassword,
  getErrorMessage,
  getMyOrganizerRequest,
  submitOrganizerRequest,
  updateProfile,
} from '../lib/api'
import { formatDateTime } from '../lib/format'
import { requestStatusLabel, roleLabel } from '../lib/labels'

export default function Profile() {
  const { user, refresh } = useAuth()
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
              autoComplete="name"
              maxLength={120}
              onChange={(e) => setFullName(e.target.value)}
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
            />
          </div>
          <div>
            <label className="block text-xs text-slate-500">Số điện thoại</label>
            <input
              value={phone}
              type="tel"
              autoComplete="tel"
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
              autoComplete="current-password"
              value={currentPassword}
              onChange={(e) => setCurrentPassword(e.target.value)}
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
            />
          </div>
          <div>
            <label className="block text-xs text-slate-500">Mật khẩu mới (tối thiểu 8 ký tự)</label>
            <input
              type="password"
              autoComplete="new-password"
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

      {user.role === 'CUSTOMER' && <OrganizerApplication defaultPhone={user.phone ?? ''} />}

      {user.role === 'ORGANIZER' && (
        <section className="rounded-2xl border border-slate-200 bg-white p-6">
          <h2 className="font-semibold text-slate-900">Kênh nhà tổ chức</h2>
          <p className="mt-1 text-sm text-slate-600">
            Đăng sự kiện, tour, theo dõi đơn đặt vé và soát vé tại{' '}
            <Link to="/organizer" className="font-medium text-brand-700 hover:underline">
              Kênh nhà tổ chức
            </Link>
            . Tài khoản nhà tổ chức không dùng để mua vé; hãy dùng một tài khoản khách hàng khi bạn muốn mua.
          </p>
        </section>
      )}
    </div>
  )
}

/** A customer applies to sell; an admin approves it, then the organizer workspace unlocks. */
function OrganizerApplication({ defaultPhone }: { defaultPhone: string }) {
  const client = useQueryClient()
  const { revalidate } = useAuth()
  const request = useQuery({ queryKey: ['my-organizer-request'], queryFn: getMyOrganizerRequest })
  const [form, setForm] = useState({ organizationName: '', phone: defaultPhone, description: '' })
  const [error, setError] = useState('')

  const submit = useMutation({
    mutationFn: () => submitOrganizerRequest(form),
    onSuccess: () => {
      setError('')
      client.invalidateQueries({ queryKey: ['my-organizer-request'] })
    },
    onError: (err) => setError(getErrorMessage(err)),
  })

  const latest = request.data
  const canApply = !latest || latest.status === 'REJECTED'

  return (
    <section id="ban-hang" className="rounded-2xl border border-brand-100 bg-brand-50 p-6">
      <h2 className="font-semibold text-brand-900">Đăng bán cùng TicketGo</h2>
      <p className="mt-1 text-sm text-brand-800">
        Bạn tổ chức sự kiện hoặc kinh doanh tour? Gửi thông tin đơn vị, đội ngũ TicketGo sẽ xét duyệt trong 1–2 ngày làm việc.
        Sau khi được duyệt, bạn có thể đăng sự kiện, tour, xem đơn đặt vé và soát vé QR.
      </p>

      {latest && (
        <div className="mt-4 rounded-xl bg-white p-4 text-sm ring-1 ring-brand-100">
          <div className="flex flex-wrap items-center gap-2">
            <span className="font-medium text-slate-900">{latest.organizationName}</span>
            <StatusBadge status={latest.status} label={requestStatusLabel(latest.status)} />
            <span className="text-xs text-slate-500">Gửi lúc {formatDateTime(latest.createdAt)}</span>
          </div>
          {latest.status === 'PENDING' && (
            <p className="mt-2 text-slate-600">Yêu cầu đang chờ xét duyệt. Bạn sẽ thấy “Kênh nhà tổ chức” trên menu ngay khi được duyệt.</p>
          )}
          {latest.status === 'APPROVED' && (
            <div className="mt-2 flex flex-wrap items-center gap-3">
              <p className="text-slate-600">Yêu cầu đã được duyệt.</p>
              <button
                onClick={() => void revalidate()}
                className="rounded-lg bg-brand-600 px-3 py-1.5 text-xs font-semibold text-white hover:bg-brand-700"
              >
                Mở kênh nhà tổ chức
              </button>
            </div>
          )}
          {latest.status === 'REJECTED' && (
            <p className="mt-2 text-rose-700">
              Lý do: {latest.reviewNote ?? 'Không có'}. Bạn có thể bổ sung thông tin và gửi lại.
            </p>
          )}
        </div>
      )}

      {canApply && !request.isLoading && (
        <form
          className="mt-4 grid gap-3 sm:grid-cols-2"
          onSubmit={(e) => {
            e.preventDefault()
            submit.mutate()
          }}
        >
          <label className="block text-sm sm:col-span-1">
            <span className="text-xs text-brand-900">Tên đơn vị / thương hiệu</span>
            <input
              required
              maxLength={160}
              autoComplete="organization"
              value={form.organizationName}
              onChange={(e) => setForm({ ...form, organizationName: e.target.value })}
              className={`mt-1 ${inputClass}`}
            />
          </label>
          <label className="block text-sm">
            <span className="text-xs text-brand-900">Số điện thoại liên hệ</span>
            <input
              required
              maxLength={20}
              type="tel"
              autoComplete="tel"
              value={form.phone}
              onChange={(e) => setForm({ ...form, phone: e.target.value })}
              className={`mt-1 ${inputClass}`}
            />
          </label>
          <label className="block text-sm sm:col-span-2">
            <span className="text-xs text-brand-900">Giới thiệu ngắn (loại sự kiện/tour, kinh nghiệm)</span>
            <textarea
              rows={3}
              maxLength={1000}
              value={form.description}
              onChange={(e) => setForm({ ...form, description: e.target.value })}
              className={`mt-1 ${inputClass}`}
            />
          </label>
          {error && <p className="text-sm text-rose-700 sm:col-span-2">{error}</p>}
          <div className="sm:col-span-2">
            <button
              disabled={submit.isPending}
              className="rounded-lg bg-brand-600 px-4 py-2 text-sm font-semibold text-white hover:bg-brand-700 disabled:opacity-60"
            >
              {submit.isPending ? 'Đang gửi...' : latest ? 'Gửi lại yêu cầu' : 'Gửi yêu cầu'}
            </button>
          </div>
        </form>
      )}
    </section>
  )
}
