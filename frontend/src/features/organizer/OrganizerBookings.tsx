import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Dialog, Empty, Notice, Panel, StatusBadge, inputBase } from '../../components/ui'
import { getErrorMessage, orgBooking, orgBookings, orgCheckin } from '../../lib/api'
import { formatCurrency, formatDateTime } from '../../lib/format'
import { bookingStatusLabel, itemTypeLabel } from '../../lib/labels'

const STATUSES = ['', 'CONFIRMED', 'PENDING', 'CANCELLED', 'EXPIRED']

/** Who booked the organizer's events and tours, how to reach them, and whether they have arrived. */
export default function OrganizerBookings() {
  const [status, setStatus] = useState('')
  const [query, setQuery] = useState('')
  const [search, setSearch] = useState('')
  const [open, setOpen] = useState<string | null>(null)
  const bookings = useQuery({
    queryKey: ['org-bookings', status, search],
    queryFn: () => orgBookings({ status: status || undefined, q: search || undefined }),
  })

  return (
    <Panel
      title="Đơn đặt vé"
      actions={
        <form
          className="flex flex-wrap gap-2"
          onSubmit={(e) => {
            e.preventDefault()
            setSearch(query.trim())
          }}
        >
          <select value={status} onChange={(e) => setStatus(e.target.value)} className={`${inputBase} w-auto`} aria-label="Lọc trạng thái">
            {STATUSES.map((s) => (
              <option key={s} value={s}>
                {s ? bookingStatusLabel(s) : 'Tất cả trạng thái'}
              </option>
            ))}
          </select>
          <input
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Mã đơn, tên, SĐT, email..."
            className={`${inputBase} w-56`}
          />
          <button className="rounded-lg bg-slate-900 px-3 py-2 text-sm font-semibold text-white">Tìm</button>
        </form>
      }
    >
      {bookings.isError && <Notice kind="error">{getErrorMessage(bookings.error)}</Notice>}
      {bookings.data?.length === 0 && <Empty>Chưa có đơn nào phù hợp.</Empty>}
      {bookings.data && bookings.data.length > 0 && (
        <div className="overflow-x-auto">
          <table className="w-full min-w-[760px] text-left text-sm">
            <thead className="text-xs text-slate-500">
              <tr className="border-b border-slate-200">
                <th className="py-2 pr-3 font-medium">Mã đơn</th>
                <th className="py-2 pr-3 font-medium">Vé / tour</th>
                <th className="py-2 pr-3 font-medium">Người đặt</th>
                <th className="py-2 pr-3 text-right font-medium">SL</th>
                <th className="py-2 pr-3 text-right font-medium">Doanh thu</th>
                <th className="py-2 pr-3 font-medium">Trạng thái</th>
                <th className="py-2 font-medium">Ngày đặt</th>
              </tr>
            </thead>
            <tbody>
              {bookings.data.map((b) => (
                <tr key={b.code} onClick={() => setOpen(b.code)} className="cursor-pointer border-b border-slate-100 hover:bg-slate-50">
                  <td className="py-2.5 pr-3 font-mono text-xs font-semibold text-brand-700">{b.code}</td>
                  <td className="py-2.5 pr-3">
                    <span className="text-xs text-slate-400">{itemTypeLabel(b.bookingType)} · </span>
                    {b.itemSummary}
                  </td>
                  <td className="py-2.5 pr-3">
                    <p className="font-medium text-slate-800">{b.contactName}</p>
                    <p className="text-xs text-slate-500">{b.contactPhone || b.contactEmail}</p>
                  </td>
                  <td className="py-2.5 pr-3 text-right">{b.quantity}</td>
                  <td className="py-2.5 pr-3 text-right font-medium">{formatCurrency(b.totalAmount)}</td>
                  <td className="py-2.5 pr-3">
                    <StatusBadge status={b.status} label={bookingStatusLabel(b.status)} />
                  </td>
                  <td className="py-2.5 text-xs text-slate-500">{formatDateTime(b.createdAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {open && <BookingDialog code={open} onClose={() => setOpen(null)} />}
    </Panel>
  )
}

function BookingDialog({ code, onClose }: { code: string; onClose: () => void }) {
  const client = useQueryClient()
  const detail = useQuery({ queryKey: ['org-booking', code], queryFn: () => orgBooking(code) })
  const [message, setMessage] = useState('')
  const [error, setError] = useState('')

  const admit = useMutation({
    mutationFn: (ticketId: number) => orgCheckin({ bookingCode: code, ticketId }),
    onSuccess: (result) => {
      setMessage(result)
      setError('')
      client.invalidateQueries({ queryKey: ['org-booking', code] })
    },
    onError: (err) => setError(getErrorMessage(err)),
  })

  const data = detail.data
  return (
    <Dialog title={`Đơn ${code}`} onClose={onClose}>
      {detail.isLoading && <p className="text-sm text-slate-500">Đang tải...</p>}
      {detail.isError && <Notice kind="error">{getErrorMessage(detail.error)}</Notice>}
      {data && (
        <div className="space-y-5 text-sm">
          <div className="flex flex-wrap items-center gap-2">
            <StatusBadge status={data.booking.status} label={bookingStatusLabel(data.booking.status)} />
            <span className="text-slate-500">Đặt lúc {formatDateTime(data.booking.createdAt)}</span>
            {data.booking.confirmedAt && <span className="text-slate-500">· Thanh toán {formatDateTime(data.booking.confirmedAt)}</span>}
          </div>

          <div className="rounded-xl bg-slate-50 p-4">
            <p className="text-xs font-semibold uppercase tracking-wide text-slate-400">Liên hệ người đặt</p>
            <p className="mt-1 font-medium text-slate-900">{data.booking.contactName}</p>
            <div className="mt-1 flex flex-wrap gap-x-4 gap-y-1">
              {data.booking.contactPhone && (
                <a href={`tel:${data.booking.contactPhone}`} className="text-brand-700 hover:underline">
                  📞 {data.booking.contactPhone}
                </a>
              )}
              {data.booking.contactEmail && (
                <a href={`mailto:${data.booking.contactEmail}`} className="text-brand-700 hover:underline">
                  ✉ {data.booking.contactEmail}
                </a>
              )}
            </div>
            {data.note && <p className="mt-2 text-slate-600">Ghi chú: {data.note}</p>}
          </div>

          <div>
            <p className="font-medium text-slate-800">Vé thuộc sự kiện/tour của bạn</p>
            <ul className="mt-2 divide-y divide-slate-100 rounded-xl border border-slate-200">
              {data.items.map((item) => (
                <li key={item.id} className="flex justify-between px-3 py-2">
                  <span>
                    {item.itemName} × {item.quantity}
                  </span>
                  <span className="text-slate-600">{formatCurrency(item.amount)}</span>
                </li>
              ))}
            </ul>
            <p className="mt-2 text-right text-slate-600">
              Doanh thu của bạn (sau giảm giá): <strong className="text-slate-900">{formatCurrency(data.booking.totalAmount)}</strong>
            </p>
          </div>

          <div>
            <p className="font-medium text-slate-800">Soát vé</p>
            {data.tickets.length === 0 ? (
              <p className="mt-1 text-slate-500">Vé chỉ được phát hành sau khi khách thanh toán.</p>
            ) : (
              <ul className="mt-2 space-y-2">
                {data.tickets.map((ticket) => (
                  <li key={ticket.ticketId} className="flex items-center justify-between rounded-xl border border-slate-200 px-3 py-2">
                    <span>
                      <span className="font-mono text-xs text-slate-400">#{ticket.ticketId}</span> {ticket.itemName} × {ticket.quantity}
                    </span>
                    {ticket.checkedInAt ? (
                      <span className="text-xs font-medium text-emerald-700">✓ Đã vào cổng {formatDateTime(ticket.checkedInAt)}</span>
                    ) : (
                      <button
                        disabled={admit.isPending}
                        onClick={() => admit.mutate(ticket.ticketId)}
                        className="rounded-lg bg-emerald-600 px-3 py-1 text-xs font-semibold text-white disabled:opacity-60"
                      >
                        Xác nhận vào cổng
                      </button>
                    )}
                  </li>
                ))}
              </ul>
            )}
            {message && <p className="mt-2 text-sm font-medium text-emerald-700">{message}</p>}
            {error && <p className="mt-2 text-sm text-rose-700">{error}</p>}
          </div>
        </div>
      )}
    </Dialog>
  )
}
