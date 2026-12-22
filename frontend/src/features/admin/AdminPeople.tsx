import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Empty, Notice, Panel, StatusBadge, inputBase } from '../../components/ui'
import { useAuth } from '../auth/auth-context'
import {
  adminOrganizerRequests,
  adminReviewOrganizerRequest,
  adminSetUserRole,
  adminSetUserStatus,
  adminUsers,
  getErrorMessage,
} from '../../lib/api'
import type { AdminUser } from '../../lib/api'
import { useConfirm } from '../../lib/confirm-context'
import { formatDateTime } from '../../lib/format'
import { requestStatusLabel, roleLabel } from '../../lib/labels'

/** Customers asking to sell on TicketGo; approving one makes the account an organizer at once. */
export function OrganizerRequests() {
  const client = useQueryClient()
  const { prompt } = useConfirm()
  const [status, setStatus] = useState('PENDING')
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const requests = useQuery({
    queryKey: ['admin-org-requests', status],
    queryFn: () => adminOrganizerRequests(status || undefined),
  })

  const review = useMutation({
    mutationFn: ({ id, approve, note }: { id: number; approve: boolean; note?: string }) =>
      adminReviewOrganizerRequest(id, approve, note),
    onSuccess: (result) => {
      setNotice(
        result.status === 'APPROVED'
          ? `Đã duyệt ${result.organizationName}. Tài khoản ${result.userEmail} giờ là nhà tổ chức.`
          : `Đã từ chối yêu cầu của ${result.organizationName}.`,
      )
      setError('')
      client.invalidateQueries({ queryKey: ['admin-org-requests'] })
      client.invalidateQueries({ queryKey: ['admin-users'] })
    },
    onError: (err) => setError(getErrorMessage(err)),
  })

  const reject = async (id: number) => {
    const note = await prompt({
      title: 'Từ chối yêu cầu này?',
      message: 'Người gửi sẽ thấy lý do để bổ sung và gửi lại.',
      label: 'Lý do (bắt buộc)',
      placeholder: 'Ví dụ: Chưa có thông tin pháp lý của công ty...',
      required: true,
      confirmLabel: 'Từ chối',
    })
    if (note) review.mutate({ id, approve: false, note })
  }

  return (
    <Panel
      title="Yêu cầu trở thành nhà tổ chức"
      actions={
        <select value={status} onChange={(e) => setStatus(e.target.value)} className={`${inputBase} w-auto`} aria-label="Lọc">
          <option value="PENDING">Chờ duyệt</option>
          <option value="APPROVED">Đã duyệt</option>
          <option value="REJECTED">Bị từ chối</option>
          <option value="">Tất cả</option>
        </select>
      }
    >
      <div className="space-y-2">
        {notice && <Notice kind="success">{notice}</Notice>}
        {error && <Notice kind="error">{error}</Notice>}
        {requests.isError && <Notice kind="error">{getErrorMessage(requests.error)}</Notice>}
      </div>
      {requests.data?.length === 0 && <Empty>Không có yêu cầu nào.</Empty>}
      <ul className="mt-2 space-y-3">
        {requests.data?.map((r) => (
          <li key={r.id} className="rounded-xl border border-slate-200 p-4 text-sm">
            <div className="flex flex-wrap items-start justify-between gap-3">
              <div className="min-w-0">
                <p className="font-semibold text-slate-900">
                  {r.organizationName} <StatusBadge status={r.status} label={requestStatusLabel(r.status)} />
                </p>
                <p className="mt-0.5 text-slate-600">
                  {r.userName} · {r.userEmail} · {r.phone}
                </p>
                {r.description && <p className="mt-2 whitespace-pre-line text-slate-700">{r.description}</p>}
                <p className="mt-2 text-xs text-slate-400">
                  Gửi {formatDateTime(r.createdAt)}
                  {r.reviewedAt && ` · Xử lý ${formatDateTime(r.reviewedAt)}`}
                </p>
                {r.reviewNote && <p className="mt-1 text-xs text-rose-700">Lý do: {r.reviewNote}</p>}
              </div>
              {r.status === 'PENDING' && (
                <div className="flex gap-2">
                  <button
                    disabled={review.isPending}
                    onClick={() => review.mutate({ id: r.id, approve: true })}
                    className="rounded-lg bg-emerald-600 px-3 py-1.5 text-xs font-semibold text-white disabled:opacity-60"
                  >
                    Duyệt
                  </button>
                  <button
                    disabled={review.isPending}
                    onClick={() => reject(r.id)}
                    className="rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-semibold text-slate-700 disabled:opacity-60"
                  >
                    Từ chối
                  </button>
                </div>
              )}
            </div>
          </li>
        ))}
      </ul>
    </Panel>
  )
}

/** Accounts: search, filter by role, lock/unlock, switch between customer and organizer. */
export function UserManagement() {
  const client = useQueryClient()
  const { confirm } = useConfirm()
  const { user: me } = useAuth()
  const [role, setRole] = useState('')
  const [query, setQuery] = useState('')
  const [search, setSearch] = useState('')
  const [error, setError] = useState('')
  const users = useQuery({
    queryKey: ['admin-users', role, search],
    queryFn: () => adminUsers({ role: role || undefined, q: search || undefined }),
  })

  const onDone = () => {
    setError('')
    client.invalidateQueries({ queryKey: ['admin-users'] })
  }
  const lock = useMutation({
    mutationFn: ({ id, enabled }: { id: number; enabled: boolean }) => adminSetUserStatus(id, enabled),
    onSuccess: onDone,
    onError: (err) => setError(getErrorMessage(err)),
  })
  const changeRole = useMutation({
    mutationFn: ({ id, role: next }: { id: number; role: 'CUSTOMER' | 'ORGANIZER' }) => adminSetUserRole(id, next),
    onSuccess: onDone,
    onError: (err) => setError(getErrorMessage(err)),
  })

  const askRole = async (u: AdminUser) => {
    const next = u.role === 'ORGANIZER' ? 'CUSTOMER' : 'ORGANIZER'
    const ok = await confirm(
      next === 'CUSTOMER'
        ? {
            title: `Chuyển ${u.fullName} về khách hàng?`,
            message: 'Họ sẽ mất quyền vào kênh nhà tổ chức ngay lập tức. Nội dung đã đăng vẫn được giữ.',
            confirmLabel: 'Chuyển về khách hàng',
          }
        : {
            title: `Cấp quyền nhà tổ chức cho ${u.fullName}?`,
            message: 'Tài khoản này sẽ đăng bán được sự kiện, tour và không mua vé được nữa.',
            confirmLabel: 'Cấp quyền',
            tone: 'primary',
          },
    )
    if (ok) changeRole.mutate({ id: u.id, role: next })
  }

  const toggleLock = async (u: AdminUser) => {
    if (u.enabled) {
      const ok = await confirm({
        title: `Khoá tài khoản ${u.email}?`,
        message: 'Người này sẽ bị đăng xuất ngay và không đăng nhập lại được cho tới khi mở khoá.',
        confirmLabel: 'Khoá tài khoản',
      })
      if (!ok) return
    }
    lock.mutate({ id: u.id, enabled: !u.enabled })
  }

  return (
    <Panel
      title="Người dùng"
      actions={
        <form
          className="flex flex-wrap gap-2"
          onSubmit={(e) => {
            e.preventDefault()
            setSearch(query.trim())
          }}
        >
          <select value={role} onChange={(e) => setRole(e.target.value)} className={`${inputBase} w-auto`} aria-label="Lọc vai trò">
            <option value="">Mọi vai trò</option>
            <option value="CUSTOMER">Khách hàng</option>
            <option value="ORGANIZER">Nhà tổ chức</option>
            <option value="ADMIN">Quản trị viên</option>
          </select>
          <input value={query} onChange={(e) => setQuery(e.target.value)} placeholder="Tên hoặc email" className={`${inputBase} w-48`} />
          <button className="rounded-lg bg-slate-900 px-3 py-2 text-sm font-semibold text-white">Tìm</button>
        </form>
      }
    >
      {error && <Notice kind="error">{error}</Notice>}
      {users.data?.length === 0 && <Empty>Không tìm thấy người dùng.</Empty>}
      {users.data && users.data.length > 0 && (
        <div className="overflow-x-auto">
          <table className="w-full min-w-[720px] text-left text-sm">
            <thead className="text-xs text-slate-500">
              <tr className="border-b border-slate-200">
                <th className="py-2 pr-3 font-medium">Người dùng</th>
                <th className="py-2 pr-3 font-medium">Vai trò</th>
                <th className="py-2 pr-3 font-medium">Trạng thái</th>
                <th className="py-2 pr-3 font-medium">Ngày tạo</th>
                <th className="py-2 font-medium" />
              </tr>
            </thead>
            <tbody>
              {users.data.map((u) => {
                const protectedAccount = u.role === 'ADMIN' || u.id === me?.id
                return (
                  <tr key={u.id} className="border-b border-slate-100">
                    <td className="py-2.5 pr-3">
                      <p className="font-medium text-slate-800">{u.fullName}</p>
                      <p className="text-xs text-slate-500">
                        {u.email}
                        {u.phone && ` · ${u.phone}`}
                      </p>
                    </td>
                    <td className="py-2.5 pr-3">{roleLabel(u.role)}</td>
                    <td className="py-2.5 pr-3">
                      <span className={`text-xs font-semibold ${u.enabled ? 'text-emerald-600' : 'text-rose-600'}`}>
                        {u.enabled ? 'Hoạt động' : 'Đã khoá'}
                      </span>
                    </td>
                    <td className="py-2.5 pr-3 text-xs text-slate-500">{formatDateTime(u.createdAt)}</td>
                    <td className="py-2.5 text-right">
                      {protectedAccount ? (
                        <span className="text-xs text-slate-400">Tài khoản quản trị</span>
                      ) : (
                        <div className="flex justify-end gap-2">
                          <button
                            disabled={changeRole.isPending}
                            onClick={() => askRole(u)}
                            className="rounded-lg border border-slate-300 px-2.5 py-1 text-xs font-medium text-slate-700 hover:bg-slate-50 disabled:opacity-50"
                          >
                            {u.role === 'ORGANIZER' ? 'Về khách hàng' : 'Cấp quyền tổ chức'}
                          </button>
                          <button
                            disabled={lock.isPending}
                            onClick={() => void toggleLock(u)}
                            className={`rounded-lg px-2.5 py-1 text-xs font-medium disabled:opacity-50 ${
                              u.enabled ? 'border border-rose-200 text-rose-600 hover:bg-rose-50' : 'bg-emerald-600 text-white'
                            }`}
                          >
                            {u.enabled ? 'Khoá' : 'Mở khoá'}
                          </button>
                        </div>
                      )}
                    </td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        </div>
      )}
    </Panel>
  )
}
