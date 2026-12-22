import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link } from 'react-router-dom'
import { Empty, Notice, Panel, StatCard, StatusBadge, Tabs, inputBase } from '../components/ui'
import EventEditor from '../features/organizer/EventEditor'
import OrganizerBookings from '../features/organizer/OrganizerBookings'
import TourEditor from '../features/organizer/TourEditor'
import { deleteEvent, deleteTour, getErrorMessage, orgBookings, orgCheckin, orgEvents, orgStats, orgTours } from '../lib/api'
import { useConfirm } from '../lib/confirm-context'
import { formatCurrency, formatDateTime } from '../lib/format'
import { bookingStatusLabel, categoryLabel, contentStatusLabel } from '../lib/labels'

type Tab = 'overview' | 'bookings' | 'events' | 'tours' | 'checkin'
type Editing = { kind: 'event' | 'tour'; id?: number } | null

export default function Organizer() {
  const client = useQueryClient()
  const { confirm } = useConfirm()
  const [tab, setTab] = useState<Tab>('overview')
  const [editing, setEditing] = useState<Editing>(null)
  const [message, setMessage] = useState('')
  const [error, setError] = useState('')

  const stats = useQuery({ queryKey: ['org-stats'], queryFn: orgStats })
  const events = useQuery({ queryKey: ['org-events'], queryFn: orgEvents })
  const tours = useQuery({ queryKey: ['org-tours'], queryFn: orgTours })
  const recent = useQuery({ queryKey: ['org-bookings', '', ''], queryFn: () => orgBookings() })

  const refresh = () => {
    for (const key of ['org-stats', 'org-events', 'org-tours', 'org-bookings']) {
      client.invalidateQueries({ queryKey: [key] })
    }
  }

  const saved = (text: string) => {
    setEditing(null)
    setMessage(text)
    setError('')
    refresh()
  }

  const remove = useMutation({
    mutationFn: ({ kind, id }: { kind: 'event' | 'tour'; id: number }) => (kind === 'event' ? deleteEvent(id) : deleteTour(id)),
    onSuccess: (result) => {
      setMessage(result === 'CANCELLED' ? 'Đã huỷ (đã có vé bán ra nên giữ lại lịch sử đơn).' : 'Đã xoá.')
      setError('')
      refresh()
    },
    onError: (err) => setError(getErrorMessage(err)),
  })

  const confirmRemove = async (kind: 'event' | 'tour', id: number, title: string, sold: number) => {
    const ok = await confirm(
      sold
        ? {
            title: `Huỷ "${title}"?`,
            message: `Đã bán ${sold} vé. Huỷ sẽ ngừng bán, các đơn đã thanh toán vẫn được giữ lại.`,
            confirmLabel: 'Huỷ bán',
            cancelLabel: 'Không huỷ',
          }
        : { title: `Xoá "${title}"?`, message: 'Thao tác này không hoàn tác được.', confirmLabel: 'Xoá' },
    )
    if (ok) remove.mutate({ kind, id })
  }

  const needsAttention = [
    ...(events.data ?? []).filter((e) => e.status === 'REJECTED' || e.status === 'HIDDEN').map((e) => ({ kind: 'event' as const, ...e })),
    ...(tours.data ?? []).filter((t) => t.status === 'REJECTED' || t.status === 'HIDDEN').map((t) => ({ kind: 'tour' as const, ...t })),
  ]
  const pendingCount = (stats.data?.pendingEvents ?? 0) + (stats.data?.pendingTours ?? 0)

  return (
    <div className="mx-auto max-w-6xl px-4 py-10">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold text-slate-900">Kênh nhà tổ chức</h1>
          <p className="mt-1 text-sm text-slate-600">Đăng bán, theo dõi đơn đặt vé và soát vé cho sự kiện, tour của bạn.</p>
        </div>
        <div className="flex gap-2">
          <button onClick={() => setEditing({ kind: 'event' })} className="rounded-lg bg-brand-600 px-4 py-2 text-sm font-semibold text-white hover:bg-brand-700">
            + Sự kiện
          </button>
          <button onClick={() => setEditing({ kind: 'tour' })} className="rounded-lg border border-brand-200 bg-white px-4 py-2 text-sm font-semibold text-brand-700 hover:bg-brand-50">
            + Tour
          </button>
        </div>
      </div>

      <div className="mt-4 space-y-2">
        {message && <Notice kind="success">{message}</Notice>}
        {error && <Notice kind="error">{error}</Notice>}
      </div>

      <div className="mt-6">
        <Tabs<Tab>
          active={tab}
          onChange={setTab}
          items={[
            { id: 'overview', label: 'Tổng quan', badge: needsAttention.length },
            { id: 'bookings', label: 'Đơn đặt vé' },
            { id: 'events', label: `Sự kiện (${events.data?.length ?? 0})` },
            { id: 'tours', label: `Tour (${tours.data?.length ?? 0})` },
            { id: 'checkin', label: 'Soát vé QR' },
          ]}
        />
      </div>

      <div className="mt-6 space-y-6">
        {tab === 'overview' && (
          <>
            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
              <StatCard label="Doanh thu (sau giảm giá)" value={stats.data && formatCurrency(stats.data.revenue)} />
              <StatCard label="Đơn đã thanh toán" value={stats.data?.orders} />
              <StatCard label="Vé đã bán" value={stats.data?.ticketsSold} />
              <StatCard label="Tỷ lệ lấp đầy" value={stats.data && `${Math.round(stats.data.fillRate * 100)}%`} />
            </div>
            {stats.isError && <Notice kind="error">{getErrorMessage(stats.error)}</Notice>}

            {pendingCount > 0 && (
              <p className="rounded-lg bg-amber-50 p-3 text-sm text-amber-800">
                {pendingCount} nội dung đang chờ quản trị viên duyệt. Nội dung sẽ hiển thị cho khách ngay khi được duyệt.
              </p>
            )}

            {needsAttention.length > 0 && (
              <Panel title="Cần bạn xử lý">
                <ul className="space-y-2 text-sm">
                  {needsAttention.map((item) => (
                    <li key={`${item.kind}-${item.id}`} className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-rose-100 bg-rose-50/50 p-3">
                      <div>
                        <p className="font-medium text-slate-900">
                          {item.title} <StatusBadge status={item.status} label={contentStatusLabel(item.status)} />
                        </p>
                        <p className="mt-0.5 text-rose-700">Lý do: {item.reviewNote ?? 'Không có'}</p>
                      </div>
                      <button onClick={() => setEditing({ kind: item.kind, id: item.id })} className="rounded-lg bg-white px-3 py-1.5 text-xs font-semibold text-brand-700 ring-1 ring-brand-200">
                        Sửa và gửi lại
                      </button>
                    </li>
                  ))}
                </ul>
              </Panel>
            )}

            <Panel
              title="Đơn mới nhất"
              actions={
                <button onClick={() => setTab('bookings')} className="text-sm font-medium text-brand-700 hover:underline">
                  Xem tất cả →
                </button>
              }
            >
              {recent.data?.length === 0 && <Empty>Chưa có ai đặt vé. Khi có đơn, bạn sẽ thấy ở đây.</Empty>}
              <ul className="divide-y divide-slate-100 text-sm">
                {recent.data?.slice(0, 6).map((b) => (
                  <li key={b.code} className="flex flex-wrap items-center justify-between gap-2 py-2.5">
                    <div>
                      <p className="font-medium text-slate-800">
                        {b.contactName} <span className="font-mono text-xs text-slate-400">{b.code}</span>
                      </p>
                      <p className="text-xs text-slate-500">
                        {b.itemSummary} · {formatDateTime(b.createdAt)}
                      </p>
                    </div>
                    <div className="flex items-center gap-3">
                      <span className="font-medium">{formatCurrency(b.totalAmount)}</span>
                      <StatusBadge status={b.status} label={bookingStatusLabel(b.status)} />
                    </div>
                  </li>
                ))}
              </ul>
            </Panel>
          </>
        )}

        {tab === 'bookings' && <OrganizerBookings />}

        {tab === 'events' && (
          <Panel title="Sự kiện của bạn">
            {events.isError && <Notice kind="error">{getErrorMessage(events.error)}</Notice>}
            {events.data?.length === 0 && <Empty>Bạn chưa có sự kiện nào. Bấm “+ Sự kiện” để đăng sự kiện đầu tiên.</Empty>}
            <ul className="divide-y divide-slate-100">
              {events.data?.map((event) => (
                <li key={event.id} className="flex flex-wrap items-center justify-between gap-3 py-3 text-sm">
                  <div className="min-w-0">
                    <p className="font-medium text-slate-900">
                      {event.status === 'PUBLISHED' ? (
                        <Link to={`/events/${event.slug}`} className="hover:text-brand-700">
                          {event.title}
                        </Link>
                      ) : (
                        event.title
                      )}
                    </p>
                    <p className="mt-0.5 flex flex-wrap items-center gap-2 text-xs text-slate-500">
                      <StatusBadge status={event.status} label={contentStatusLabel(event.status)} />
                      {categoryLabel(event.category)} · {formatDateTime(event.startAt)} · Đã bán {event.sold}/{event.quota}
                    </p>
                    {event.reviewNote && <p className="mt-1 text-xs text-rose-700">Lý do: {event.reviewNote}</p>}
                  </div>
                  <div className="flex gap-2">
                    {event.status !== 'CANCELLED' && (
                      <button onClick={() => setEditing({ kind: 'event', id: event.id })} className="rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50">
                        Sửa
                      </button>
                    )}
                    {event.status !== 'CANCELLED' && (
                      <button onClick={() => confirmRemove('event', event.id, event.title, event.sold)} className="rounded-lg border border-rose-200 px-3 py-1.5 text-xs font-medium text-rose-600 hover:bg-rose-50">
                        {event.sold ? 'Huỷ' : 'Xoá'}
                      </button>
                    )}
                  </div>
                </li>
              ))}
            </ul>
          </Panel>
        )}

        {tab === 'tours' && (
          <Panel title="Tour của bạn">
            {tours.isError && <Notice kind="error">{getErrorMessage(tours.error)}</Notice>}
            {tours.data?.length === 0 && <Empty>Bạn chưa có tour nào. Bấm “+ Tour” để đăng tour đầu tiên.</Empty>}
            <ul className="divide-y divide-slate-100">
              {tours.data?.map((tour) => (
                <li key={tour.id} className="flex flex-wrap items-center justify-between gap-3 py-3 text-sm">
                  <div className="min-w-0">
                    <p className="font-medium text-slate-900">
                      {tour.status === 'PUBLISHED' ? (
                        <Link to={`/tours/${tour.slug}`} className="hover:text-brand-700">
                          {tour.title}
                        </Link>
                      ) : (
                        tour.title
                      )}
                    </p>
                    <p className="mt-0.5 flex flex-wrap items-center gap-2 text-xs text-slate-500">
                      <StatusBadge status={tour.status} label={contentStatusLabel(tour.status)} />
                      {tour.destination} · {tour.durationDays} ngày · từ {formatCurrency(tour.basePrice)} · Đã đặt {tour.sold}/{tour.quota}
                    </p>
                    {tour.reviewNote && <p className="mt-1 text-xs text-rose-700">Lý do: {tour.reviewNote}</p>}
                  </div>
                  <div className="flex gap-2">
                    {tour.status !== 'CANCELLED' && (
                      <button onClick={() => setEditing({ kind: 'tour', id: tour.id })} className="rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50">
                        Sửa
                      </button>
                    )}
                    {tour.status !== 'CANCELLED' && (
                      <button onClick={() => confirmRemove('tour', tour.id, tour.title, tour.sold)} className="rounded-lg border border-rose-200 px-3 py-1.5 text-xs font-medium text-rose-600 hover:bg-rose-50">
                        {tour.sold ? 'Huỷ' : 'Xoá'}
                      </button>
                    )}
                  </div>
                </li>
              ))}
            </ul>
          </Panel>
        )}

        {tab === 'checkin' && <CheckinPanel />}
      </div>

      {editing?.kind === 'event' && <EventEditor id={editing.id} onClose={() => setEditing(null)} onSaved={saved} />}
      {editing?.kind === 'tour' && <TourEditor id={editing.id} onClose={() => setEditing(null)} onSaved={saved} />}
    </div>
  )
}

type BarcodeDetectorCtor = new (opts: { formats: string[] }) => {
  detect: (image: ImageBitmap) => Promise<{ rawValue: string }[]>
}

/** Admit a guest at the gate by the QR on their ticket, or by booking code and ticket number. */
function CheckinPanel() {
  const client = useQueryClient()
  const [form, setForm] = useState({ bookingCode: '', ticketId: '', qrPayload: '' })
  const [message, setMessage] = useState('')
  const [error, setError] = useState('')

  const checkin = useMutation({
    mutationFn: () => {
      const bookingCode = form.bookingCode.trim().toUpperCase()
      return orgCheckin(form.qrPayload ? { bookingCode, qrPayload: form.qrPayload } : { bookingCode, ticketId: Number(form.ticketId) })
    },
    onSuccess: (result) => {
      setMessage(`${result} · ${form.bookingCode.toUpperCase()}`)
      setError('')
      setForm({ bookingCode: '', ticketId: '', qrPayload: '' })
      client.invalidateQueries({ queryKey: ['org-booking'] })
    },
    onError: (err) => {
      setMessage('')
      setError(getErrorMessage(err))
    },
  })

  const scan = async (file: File) => {
    const Detector = (window as unknown as { BarcodeDetector?: BarcodeDetectorCtor }).BarcodeDetector
    if (!Detector) {
      setError('Trình duyệt chưa hỗ trợ đọc QR từ ảnh, vui lòng nhập mã đơn và số vé.')
      return
    }
    try {
      const results = await new Detector({ formats: ['qr_code'] }).detect(await createImageBitmap(file))
      const raw = results[0]?.rawValue ?? ''
      const [prefix, bookingCode] = raw.split('|')
      if (prefix === 'TICKET' && bookingCode) {
        setForm({ bookingCode, ticketId: '', qrPayload: raw })
        setMessage('Đã đọc mã QR, bấm “Xác nhận vào cổng”.')
        setError('')
      } else {
        setError('Ảnh không chứa mã vé TicketGo hợp lệ.')
      }
    } catch {
      setError('Không đọc được ảnh QR.')
    }
  }

  return (
    <Panel title="Soát vé tại cổng">
      <p className="text-sm text-slate-600">
        Quét QR trên vé của khách, hoặc nhập mã đơn và số vé (in dưới mã QR). Chỉ soát được vé thuộc sự kiện/tour của bạn, mỗi vé một lần.
      </p>
      <form
        className="mt-4 flex flex-wrap items-end gap-2"
        onSubmit={(e) => {
          e.preventDefault()
          checkin.mutate()
        }}
      >
        <label className="text-sm">
          <span className="text-xs text-slate-500">Mã đơn</span>
          <input
            required
            value={form.bookingCode}
            onChange={(e) => setForm({ ...form, bookingCode: e.target.value, qrPayload: '' })}
            placeholder="TKT..."
            className={`${inputBase} mt-1 w-40 font-mono uppercase`}
          />
        </label>
        <label className="text-sm">
          <span className="text-xs text-slate-500">Số vé</span>
          <input
            required={!form.qrPayload}
            type="number"
            min={1}
            value={form.ticketId}
            onChange={(e) => setForm({ ...form, ticketId: e.target.value, qrPayload: '' })}
            className={`${inputBase} mt-1 w-28`}
          />
        </label>
        <button disabled={checkin.isPending} className="rounded-lg bg-emerald-600 px-4 py-2 text-sm font-semibold text-white disabled:opacity-60">
          {checkin.isPending ? 'Đang soát...' : 'Xác nhận vào cổng'}
        </button>
        <label className="cursor-pointer rounded-lg border border-slate-300 px-3 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50">
          📷 Quét ảnh QR
          <input
            type="file"
            accept="image/*"
            capture="environment"
            className="hidden"
            onChange={(e) => {
              const file = e.target.files?.[0]
              e.target.value = ''
              if (file) void scan(file)
            }}
          />
        </label>
      </form>
      {message && <p className="mt-3 text-sm font-medium text-emerald-700">{message}</p>}
      {error && <p className="mt-3 text-sm text-rose-700">{error}</p>}
    </Panel>
  )
}
