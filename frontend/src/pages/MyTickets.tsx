import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link } from 'react-router-dom'
import { cancelBooking, getErrorMessage, getTickets, listBookings } from '../lib/api'
import type { Ticket } from '../lib/api'
import { useConfirm } from '../lib/confirm-context'
import { formatDate } from '../lib/datetime'
import { formatCurrency, formatDateTime } from '../lib/format'
import { bookingStatusLabel, itemTypeLabel, statusTone } from '../lib/labels'

export default function MyTickets() {
  const client = useQueryClient()
  const { confirm } = useConfirm()
  const bookings = useQuery({ queryKey: ['bookings'], queryFn: listBookings })
  const [openCode, setOpenCode] = useState<string | null>(null)
  const [error, setError] = useState('')
  // Read the clock once per visit; the list does not need to change while it is open.
  const [now] = useState(() => Date.now())

  const cancel = useMutation({
    mutationFn: cancelBooking,
    onSuccess: () => {
      client.invalidateQueries({ queryKey: ['bookings'] })
      client.invalidateQueries({ queryKey: ['tickets'] })
    },
    onError: (err) => setError(getErrorMessage(err)),
  })

  const tickets = useQuery({
    queryKey: ['tickets', openCode],
    queryFn: () => getTickets(openCode as string),
    enabled: !!openCode,
  })

  return (
    <div className="mx-auto max-w-4xl px-4 py-10">
      <h1 className="text-2xl font-bold text-slate-900">Vé của tôi</h1>

      {bookings.isLoading && <p className="mt-6 text-slate-500">Đang tải...</p>}
      {error && <p className="mt-6 rounded-lg bg-rose-50 p-3 text-sm text-rose-700">{error}</p>}
      {bookings.isError && <p className="mt-6 text-rose-600">{getErrorMessage(bookings.error)}</p>}
      {bookings.data?.length === 0 && (
        <p className="mt-6 text-slate-600">
          Bạn chưa có đơn nào. <Link to="/events" className="text-brand-700 underline">Khám phá sự kiện</Link>
        </p>
      )}

      <div className="mt-6 space-y-3">
        {bookings.data?.map((booking) => {
          // Check-in state is only known once the tickets of this booking have been loaded.
          const hasCheckedIn = client
            .getQueryData<Ticket[]>(['tickets', booking.code])
            ?.some((ticket) => ticket.checkedInAt)
          // Once the event has started (or the tour has left) the booking can be reviewed, not cancelled.
          const experienced = !!booking.startsAt && now >= Date.parse(booking.startsAt)
          const contentPath = booking.contentSlug
            ? `/${booking.bookingType === 'TOUR' ? 'tours' : 'events'}/${booking.contentSlug}`
            : null
          return (
            <div key={booking.code} className="rounded-2xl border border-slate-200 bg-white p-5">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div>
                  {contentPath ? (
                    <Link to={contentPath} className="font-semibold text-slate-900 hover:text-brand-700">
                      {booking.itemsSummary || itemTypeLabel(booking.bookingType)}
                    </Link>
                  ) : (
                    <p className="font-semibold text-slate-900">{booking.itemsSummary || itemTypeLabel(booking.bookingType)}</p>
                  )}
                  {booking.startsAt && booking.status === 'CONFIRMED' && (
                    <p className="text-xs text-slate-500">
                      {booking.bookingType === 'TOUR'
                        ? `${experienced ? 'Đã khởi hành' : 'Khởi hành'} ngày ${formatDate(booking.startsAt)}`
                        : `${experienced ? 'Đã diễn ra' : 'Diễn ra'} lúc ${formatDateTime(booking.startsAt)}`}
                    </p>
                  )}
                  <p className="text-sm text-slate-600">
                    Mã đơn {booking.code} · {itemTypeLabel(booking.bookingType)} · đặt lúc {formatDateTime(booking.createdAt)}
                  </p>
                </div>
                <div className="text-right">
                  <p className="font-bold text-brand-700">{formatCurrency(booking.totalAmount)}</p>
                  <span className={`mt-1 inline-block rounded-full px-2 py-0.5 text-xs font-medium ring-1 ${statusTone(booking.status)}`}>
                    {bookingStatusLabel(booking.status)}
                  </span>
                </div>
              </div>

              <div className="mt-3 flex flex-wrap gap-3 text-sm">
                {booking.status === 'PENDING' && (
                  <Link to={`/pay/${booking.code}`} className="rounded-lg bg-brand-600 px-3 py-1.5 font-medium text-white">
                    Thanh toán
                  </Link>
                )}
                {booking.status === 'CONFIRMED' && (
                  <button
                    onClick={() => setOpenCode(openCode === booking.code ? null : booking.code)}
                    className="rounded-lg border border-slate-300 px-3 py-1.5 font-medium text-slate-700"
                  >
                    {openCode === booking.code ? 'Đóng vé' : 'Xem vé QR'}
                  </button>
                )}
                {booking.status === 'CONFIRMED' && experienced && contentPath && (
                  <Link
                    to={`${contentPath}#danh-gia`}
                    className="rounded-lg bg-amber-500 px-3 py-1.5 font-medium text-white hover:bg-amber-600"
                  >
                    ★ Viết đánh giá
                  </Link>
                )}
                {(booking.status === 'PENDING' || (booking.status === 'CONFIRMED' && !hasCheckedIn && !experienced)) && (
                  <button
                    disabled={cancel.isPending}
                    onClick={async () => {
                      const ok = await confirm({
                        title: `Huỷ đơn ${booking.code}?`,
                        message:
                          booking.status === 'CONFIRMED'
                            ? 'Vé của đơn này sẽ mất hiệu lực và chỗ được trả lại để người khác mua.'
                            : 'Chỗ đang giữ cho bạn sẽ được trả lại.',
                        confirmLabel: 'Huỷ đơn',
                        cancelLabel: 'Giữ đơn',
                      })
                      if (ok) {
                        setError('')
                        cancel.mutate(booking.code)
                      }
                    }}
                    className="rounded-lg border border-rose-200 px-3 py-1.5 font-medium text-rose-600 disabled:opacity-50"
                  >
                    Hủy đơn
                  </button>
                )}
              </div>

              {openCode === booking.code && (
                <div className="mt-4 rounded-xl bg-slate-50 p-4">
                  {tickets.isLoading && <p className="text-sm text-slate-500">Đang tạo mã QR...</p>}
                  {tickets.data?.map((ticket) => (
                    <div key={ticket.ticketId} className="mb-4 flex items-center gap-4 last:mb-0">
                      <img
                        src={`data:image/png;base64,${ticket.qrPngBase64}`}
                        alt="QR vé"
                        className="size-36 rounded-lg bg-white p-2 ring-1 ring-slate-200"
                      />
                      <div>
                        <p className="font-medium text-slate-900">{ticket.itemName}</p>
                        <p className="text-sm text-slate-600">Mã vé: {ticket.ticketId}</p>
                        <p className="text-sm text-slate-600">Số lượng: {ticket.quantity}</p>
                        {ticket.checkedInAt ? (
                          <p className="mt-1 text-xs font-medium text-amber-700">
                            Đã soát lúc {formatDateTime(ticket.checkedInAt)}
                          </p>
                        ) : (
                          <p className="mt-1 text-xs text-slate-500">Chưa soát. Xuất trình mã này tại cổng soát vé.</p>
                        )}
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>
          )
        })}
      </div>
    </div>
  )
}
