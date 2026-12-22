import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link } from 'react-router-dom'
import { Dialog, Empty, Notice, Panel, StatusBadge, inputBase } from '../../components/ui'
import {
  adminBooking,
  adminBookings,
  adminContent,
  adminSetContentStatus,
  adminUsers,
  getErrorMessage,
} from '../../lib/api'
import type { AdminContent } from '../../lib/api'
import { useConfirm } from '../../lib/confirm-context'
import { formatCurrency, formatDateTime } from '../../lib/format'
import { bookingStatusLabel, contentStatusLabel, itemTypeLabel } from '../../lib/labels'

/** Every event and tour: approve what is waiting, reject with a reason, take down what breaks the rules. */
export function ContentModeration() {
  const client = useQueryClient()
  const { prompt } = useConfirm()
  const [status, setStatus] = useState('PENDING')
  const [type, setType] = useState('')
  const [query, setQuery] = useState('')
  const [search, setSearch] = useState('')
  const [error, setError] = useState('')
  const content = useQuery({
    queryKey: ['admin-content', status, type, search],
    queryFn: () => adminContent({ status: status || undefined, type: type || undefined, q: search || undefined }),
  })
  // Organizer names come from the user list the admin can already see.
  const organizers = useQuery({ queryKey: ['admin-users', 'ORGANIZER', ''], queryFn: () => adminUsers({ role: 'ORGANIZER' }) })
  const organizerName = (id: number) => organizers.data?.find((u) => u.id === id)?.fullName ?? `Nhà tổ chức #${id}`

  const decide = useMutation({
    mutationFn: ({ item, next, note }: { item: AdminContent; next: string; note?: string }) =>
      adminSetContentStatus(item.type, item.id, next, note),
    onSuccess: () => {
      setError('')
      client.invalidateQueries({ queryKey: ['admin-content'] })
      client.invalidateQueries({ queryKey: ['admin-stats'] })
    },
    onError: (err) => setError(getErrorMessage(err)),
  })

  const withReason = async (item: AdminContent, next: 'REJECTED' | 'HIDDEN') => {
    const rejecting = next === 'REJECTED'
    const note = await prompt({
      title: rejecting ? `Từ chối "${item.title}"?` : `Gỡ "${item.title}" khỏi trang bán?`,
      message: rejecting
        ? 'Nội dung sẽ không được đăng bán. Nhà tổ chức sẽ thấy lý do để sửa và gửi duyệt lại.'
        : 'Khách sẽ không còn thấy và đặt được nội dung này. Các đơn đã thanh toán vẫn được giữ.',
      label: 'Lý do (bắt buộc)',
      placeholder: 'Ví dụ: Ảnh bìa không đúng sự kiện, thiếu thông tin địa điểm...',
      required: true,
      confirmLabel: rejecting ? 'Từ chối' : 'Gỡ nội dung',
    })
    if (note) decide.mutate({ item, next, note })
  }

  return (
    <Panel
      title="Kiểm duyệt nội dung"
      actions={
        <form
          className="flex flex-wrap gap-2"
          onSubmit={(e) => {
            e.preventDefault()
            setSearch(query.trim())
          }}
        >
          <select value={status} onChange={(e) => setStatus(e.target.value)} className={`${inputBase} w-auto`} aria-label="Trạng thái">
            <option value="PENDING">Chờ duyệt</option>
            <option value="PUBLISHED">Đang bán</option>
            <option value="REJECTED">Bị từ chối</option>
            <option value="HIDDEN">Đã gỡ</option>
            <option value="CANCELLED">Đã huỷ</option>
            <option value="">Tất cả</option>
          </select>
          <select value={type} onChange={(e) => setType(e.target.value)} className={`${inputBase} w-auto`} aria-label="Loại">
            <option value="">Sự kiện & tour</option>
            <option value="EVENT">Sự kiện</option>
            <option value="TOUR">Tour</option>
          </select>
          <input value={query} onChange={(e) => setQuery(e.target.value)} placeholder="Tên, nơi diễn ra" className={`${inputBase} w-44`} />
          <button className="rounded-lg bg-slate-900 px-3 py-2 text-sm font-semibold text-white">Lọc</button>
        </form>
      }
    >
      {error && <Notice kind="error">{error}</Notice>}
      {content.isError && <Notice kind="error">{getErrorMessage(content.error)}</Notice>}
      {content.data?.length === 0 && <Empty>Không có nội dung nào ở trạng thái này.</Empty>}
      <ul className="divide-y divide-slate-100">
        {content.data?.map((item) => (
          <li key={`${item.type}-${item.id}`} className="flex flex-wrap items-center justify-between gap-3 py-3 text-sm">
            <div className="min-w-0">
              <p className="font-medium text-slate-900">
                {item.status === 'PUBLISHED' ? (
                  <Link to={`/${item.type === 'EVENT' ? 'events' : 'tours'}/${item.slug}`} target="_blank" className="hover:text-brand-700">
                    {item.title} ↗
                  </Link>
                ) : (
                  item.title
                )}
              </p>
              <p className="mt-0.5 flex flex-wrap items-center gap-2 text-xs text-slate-500">
                <StatusBadge status={item.status} label={contentStatusLabel(item.status)} />
                {itemTypeLabel(item.type)} · {item.place ?? '—'} · {formatDateTime(item.startsAt)} · {organizerName(item.organizerId)}
              </p>
              {item.reviewNote && <p className="mt-1 text-xs text-rose-700">Lý do: {item.reviewNote}</p>}
            </div>
            <div className="flex gap-2">
              {(item.status === 'PENDING' || item.status === 'REJECTED' || item.status === 'HIDDEN') && (
                <button
                  disabled={decide.isPending}
                  onClick={() => decide.mutate({ item, next: 'PUBLISHED' })}
                  className="rounded-lg bg-emerald-600 px-3 py-1.5 text-xs font-semibold text-white disabled:opacity-60"
                >
                  {item.status === 'PENDING' ? 'Duyệt' : 'Mở bán lại'}
                </button>
              )}
              {item.status === 'PENDING' && (
                <button
                  disabled={decide.isPending}
                  onClick={() => withReason(item, 'REJECTED')}
                  className="rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-semibold text-slate-700 disabled:opacity-60"
                >
                  Từ chối
                </button>
              )}
              {item.status === 'PUBLISHED' && (
                <button
                  disabled={decide.isPending}
                  onClick={() => withReason(item, 'HIDDEN')}
                  className="rounded-lg border border-rose-200 px-3 py-1.5 text-xs font-semibold text-rose-600 disabled:opacity-60"
                >
                  Gỡ xuống
                </button>
              )}
            </div>
          </li>
        ))}
      </ul>
    </Panel>
  )
}

const BOOKING_STATUSES = ['', 'CONFIRMED', 'PENDING', 'CANCELLED', 'EXPIRED']

/** All orders on the platform, for customer support and reconciliation. */
export function AllBookings() {
  const [status, setStatus] = useState('')
  const [query, setQuery] = useState('')
  const [search, setSearch] = useState('')
  const [open, setOpen] = useState<string | null>(null)
  const bookings = useQuery({
    queryKey: ['admin-bookings', status, search],
    queryFn: () => adminBookings({ status: status || undefined, q: search || undefined }),
  })

  return (
    <Panel
      title="Tất cả đơn hàng"
      actions={
        <form
          className="flex flex-wrap gap-2"
          onSubmit={(e) => {
            e.preventDefault()
            setSearch(query.trim())
          }}
        >
          <select value={status} onChange={(e) => setStatus(e.target.value)} className={`${inputBase} w-auto`} aria-label="Trạng thái">
            {BOOKING_STATUSES.map((s) => (
              <option key={s} value={s}>
                {s ? bookingStatusLabel(s) : 'Tất cả trạng thái'}
              </option>
            ))}
          </select>
          <input value={query} onChange={(e) => setQuery(e.target.value)} placeholder="Mã đơn, tên, SĐT, email" className={`${inputBase} w-52`} />
          <button className="rounded-lg bg-slate-900 px-3 py-2 text-sm font-semibold text-white">Tìm</button>
        </form>
      }
    >
      {bookings.isError && <Notice kind="error">{getErrorMessage(bookings.error)}</Notice>}
      {bookings.data?.length === 0 && <Empty>Không có đơn phù hợp.</Empty>}
      {bookings.data && bookings.data.length > 0 && (
        <div className="overflow-x-auto">
          <table className="w-full min-w-[760px] text-left text-sm">
            <thead className="text-xs text-slate-500">
              <tr className="border-b border-slate-200">
                <th className="py-2 pr-3 font-medium">Mã đơn</th>
                <th className="py-2 pr-3 font-medium">Nội dung</th>
                <th className="py-2 pr-3 font-medium">Khách hàng</th>
                <th className="py-2 pr-3 text-right font-medium">Thanh toán</th>
                <th className="py-2 pr-3 font-medium">Trạng thái</th>
                <th className="py-2 font-medium">Ngày đặt</th>
              </tr>
            </thead>
            <tbody>
              {bookings.data.map((b) => (
                <tr key={b.code} onClick={() => setOpen(b.code)} className="cursor-pointer border-b border-slate-100 hover:bg-slate-50">
                  <td className="py-2.5 pr-3 font-mono text-xs font-semibold text-brand-700">{b.code}</td>
                  <td className="max-w-[260px] truncate py-2.5 pr-3" title={b.itemsSummary}>
                    <span className="text-xs text-slate-400">{itemTypeLabel(b.bookingType)} · </span>
                    {b.itemsSummary}
                  </td>
                  <td className="py-2.5 pr-3">
                    <p className="font-medium text-slate-800">{b.contactName}</p>
                    <p className="text-xs text-slate-500">{b.contactEmail}</p>
                  </td>
                  <td className="py-2.5 pr-3 text-right font-medium">{formatCurrency(b.totalAmount)}</td>
                  <td className="py-2.5 pr-3">
                    <StatusBadge status={b.status} label={bookingStatusLabel(b.status)} />
                  </td>
                  <td className="py-2.5 text-xs text-slate-500">{formatDateTime(b.createdAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
          <p className="mt-2 text-xs text-slate-400">Hiển thị tối đa 300 đơn mới nhất. Dùng bộ lọc để tìm đơn cũ hơn.</p>
        </div>
      )}
      {open && <AdminBookingDialog code={open} onClose={() => setOpen(null)} />}
    </Panel>
  )
}

function AdminBookingDialog({ code, onClose }: { code: string; onClose: () => void }) {
  const detail = useQuery({ queryKey: ['admin-booking', code], queryFn: () => adminBooking(code) })
  const data = detail.data
  return (
    <Dialog title={`Đơn ${code}`} onClose={onClose}>
      {detail.isLoading && <p className="text-sm text-slate-500">Đang tải...</p>}
      {detail.isError && <Notice kind="error">{getErrorMessage(detail.error)}</Notice>}
      {data && (
        <div className="space-y-4 text-sm">
          <div className="flex flex-wrap items-center gap-2">
            <StatusBadge status={data.booking.status} label={bookingStatusLabel(data.booking.status)} />
            <span className="text-slate-500">Đặt {formatDateTime(data.booking.createdAt)}</span>
            {data.booking.confirmedAt && <span className="text-slate-500">· Thanh toán {formatDateTime(data.booking.confirmedAt)}</span>}
          </div>
          <div className="rounded-xl bg-slate-50 p-4">
            <p className="font-medium text-slate-900">
              {data.booking.contactName} <span className="text-xs text-slate-400">(tài khoản #{data.booking.userId})</span>
            </p>
            <p className="text-slate-600">
              {data.booking.contactEmail}
              {data.booking.contactPhone && ` · ${data.booking.contactPhone}`}
            </p>
            {data.note && <p className="mt-2 text-slate-600">Ghi chú: {data.note}</p>}
          </div>
          <ul className="divide-y divide-slate-100 rounded-xl border border-slate-200">
            {data.items.map((item) => (
              <li key={item.id} className="flex justify-between px-3 py-2">
                <span>
                  {item.itemName} × {item.quantity}
                </span>
                <span>{formatCurrency(item.amount)}</span>
              </li>
            ))}
          </ul>
          <div className="space-y-1 text-right text-slate-600">
            <p>Tạm tính: {formatCurrency(data.booking.subtotal)}</p>
            {data.booking.discountAmount > 0 && <p>Giảm giá: −{formatCurrency(data.booking.discountAmount)}</p>}
            <p className="text-base font-semibold text-slate-900">Tổng: {formatCurrency(data.booking.totalAmount)}</p>
          </div>
          {data.tickets.length > 0 && (
            <div>
              <p className="font-medium text-slate-800">Vé đã phát hành</p>
              <ul className="mt-2 space-y-1">
                {data.tickets.map((t) => (
                  <li key={t.ticketId} className="flex justify-between text-slate-600">
                    <span>
                      #{t.ticketId} {t.itemName} × {t.quantity}
                    </span>
                    <span className={t.checkedInAt ? 'text-emerald-700' : 'text-slate-400'}>
                      {t.checkedInAt ? `Đã vào cổng ${formatDateTime(t.checkedInAt)}` : 'Chưa sử dụng'}
                    </span>
                  </li>
                ))}
              </ul>
            </div>
          )}
        </div>
      )}
    </Dialog>
  )
}
