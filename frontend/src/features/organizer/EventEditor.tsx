import { useMutation, useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { Dialog, Field, Notice, inputClass } from '../../components/ui'
import { createEvent, getErrorMessage, listVenues, orgEvent, updateEvent } from '../../lib/api'
import type { EventPayload, OrgEventDetail } from '../../lib/api'
import { toLocalInput } from '../../lib/datetime'

type TicketRow = { id?: number; name: string; price: number; quota: number; maxPerOrder: number; sold: number }

const CATEGORIES = [
  { value: 'music', label: 'Âm nhạc' },
  { value: 'theater', label: 'Sân khấu' },
  { value: 'workshop', label: 'Workshop' },
  { value: 'sport', label: 'Thể thao' },
]

/** Create a new event, or load an existing one and edit every field (id given). */
export default function EventEditor({ id, onClose, onSaved }: { id?: number; onClose: () => void; onSaved: (message: string) => void }) {
  const detail = useQuery({ queryKey: ['org-event', id], queryFn: () => orgEvent(id as number), enabled: id !== undefined })

  return (
    <Dialog title={id ? 'Sửa sự kiện' : 'Tạo sự kiện mới'} onClose={onClose}>
      {id && detail.isLoading && <p className="text-sm text-slate-500">Đang tải...</p>}
      {id && detail.isError && <Notice kind="error">{getErrorMessage(detail.error)}</Notice>}
      {(!id || detail.data) && <EventForm initial={detail.data} onClose={onClose} onSaved={onSaved} />}
    </Dialog>
  )
}

function EventForm({ initial, onClose, onSaved }: { initial?: OrgEventDetail; onClose: () => void; onSaved: (message: string) => void }) {
  const venues = useQuery({ queryKey: ['public-venues'], queryFn: listVenues })
  const [form, setForm] = useState({
    title: initial?.title ?? '',
    category: (initial?.category ?? 'music').toLowerCase(),
    startAt: toLocalInput(initial?.startAt),
    endAt: toLocalInput(initial?.endAt),
    venueName: initial?.venueName ?? '',
    address: initial?.address ?? '',
    city: initial?.city ?? '',
    coverImageUrl: initial?.coverImageUrl ?? '',
    description: initial?.description ?? '',
  })
  const [tickets, setTickets] = useState<TicketRow[]>(
    initial?.tickets.map((t) => ({ ...t })) ?? [{ name: 'Vé thường', price: 300000, quota: 100, maxPerOrder: 4, sold: 0 }],
  )
  const [error, setError] = useState('')

  // Unchanged times are sent back exactly as stored, so they never count as an edit needing review.
  const time = (local: string, original?: string) => (original && toLocalInput(original) === local ? original : local)

  const save = useMutation({
    mutationFn: () => {
      const payload: EventPayload = {
        title: form.title.trim(),
        category: form.category,
        description: form.description,
        startAt: time(form.startAt, initial?.startAt),
        endAt: form.endAt ? time(form.endAt, initial?.endAt) : undefined,
        venueName: form.venueName,
        address: form.address,
        city: form.city,
        coverImageUrl: form.coverImageUrl,
        tickets: tickets.map(({ name, price, quota, maxPerOrder }) => ({
          name: name.trim(),
          price: Number(price),
          quota: Number(quota),
          maxPerOrder: Number(maxPerOrder),
        })),
      }
      if (initial) return updateEvent(initial.id, payload)
      return createEvent({
        ...payload,
        title: form.title.trim(),
        category: form.category,
        startAt: form.startAt,
        tickets: payload.tickets ?? [],
      })
    },
    onSuccess: (saved) =>
      onSaved(
        !initial
          ? 'Đã gửi sự kiện, quản trị viên sẽ duyệt trước khi mở bán.'
          : saved.status === 'PENDING'
            ? 'Đã lưu. Thay đổi cần quản trị viên duyệt lại trước khi hiển thị.'
            : 'Đã lưu thay đổi.',
      ),
    onError: (err) => setError(getErrorMessage(err)),
  })

  const setTicket = (index: number, patch: Partial<TicketRow>) =>
    setTickets((rows) => rows.map((row, i) => (i === index ? { ...row, ...patch } : row)))

  return (
    <form
      className="space-y-4"
      onSubmit={(e) => {
        e.preventDefault()
        setError('')
        save.mutate()
      }}
    >
      {initial?.reviewNote && (
        <Notice kind="error">Lý do từ chối / gỡ: {initial.reviewNote}. Sửa lại và lưu để gửi duyệt lại.</Notice>
      )}
      {initial?.status === 'PUBLISHED' && (
        <p className="rounded-lg bg-amber-50 p-3 text-xs text-amber-800">
          Sự kiện đang bán. Đổi tên, mô tả, thời gian, địa điểm hoặc hạng vé sẽ tạm ẩn sự kiện để quản trị viên duyệt lại.
        </p>
      )}
      <div className="grid gap-3 sm:grid-cols-2">
        <div className="sm:col-span-2">
          <Field label="Tên sự kiện">
            <input required maxLength={200} value={form.title} onChange={(e) => setForm({ ...form, title: e.target.value })} className={inputClass} />
          </Field>
        </div>
        <Field label="Thể loại">
          <select value={form.category} onChange={(e) => setForm({ ...form, category: e.target.value })} className={inputClass}>
            {CATEGORIES.map((c) => (
              <option key={c.value} value={c.value}>
                {c.label}
              </option>
            ))}
          </select>
        </Field>
        <Field label="Ảnh bìa (URL)">
          <input value={form.coverImageUrl} onChange={(e) => setForm({ ...form, coverImageUrl: e.target.value })} placeholder="https://..." className={inputClass} />
        </Field>
        <Field label="Bắt đầu">
          <input required type="datetime-local" value={form.startAt} onChange={(e) => setForm({ ...form, startAt: e.target.value })} className={inputClass} />
        </Field>
        <Field label="Kết thúc">
          <input type="datetime-local" value={form.endAt} onChange={(e) => setForm({ ...form, endAt: e.target.value })} className={inputClass} />
        </Field>
        {venues.data && venues.data.length > 0 && (
          <div className="sm:col-span-2">
            <Field label="Chọn nhanh địa điểm có sẵn">
              <select
                value=""
                onChange={(e) => {
                  const venue = venues.data?.find((v) => String(v.id) === e.target.value)
                  if (venue) setForm({ ...form, venueName: venue.name, address: venue.address, city: venue.city })
                }}
                className={inputClass}
              >
                <option value="">— Chọn để điền tự động —</option>
                {venues.data.map((v) => (
                  <option key={v.id} value={v.id}>
                    {v.name} · {v.city}
                  </option>
                ))}
              </select>
            </Field>
          </div>
        )}
        <Field label="Tên địa điểm">
          <input value={form.venueName} onChange={(e) => setForm({ ...form, venueName: e.target.value })} className={inputClass} />
        </Field>
        <Field label="Thành phố">
          <input value={form.city} onChange={(e) => setForm({ ...form, city: e.target.value })} className={inputClass} />
        </Field>
        <div className="sm:col-span-2">
          <Field label="Địa chỉ">
            <input value={form.address} onChange={(e) => setForm({ ...form, address: e.target.value })} className={inputClass} />
          </Field>
        </div>
        <div className="sm:col-span-2">
          <Field label="Mô tả">
            <textarea rows={4} value={form.description} onChange={(e) => setForm({ ...form, description: e.target.value })} className={inputClass} />
          </Field>
        </div>
      </div>

      <div>
        <div className="flex items-center justify-between">
          <p className="text-sm font-medium text-slate-700">Hạng vé</p>
          <button
            type="button"
            onClick={() => setTickets((rows) => [...rows, { name: '', price: 0, quota: 50, maxPerOrder: 4, sold: 0 }])}
            className="text-xs font-semibold text-brand-700 hover:underline"
          >
            + Thêm hạng vé
          </button>
        </div>
        <div className="mt-2 space-y-2">
          <div className="hidden grid-cols-[1fr_120px_90px_90px_32px] gap-2 text-xs text-slate-500 sm:grid">
            <span>Tên hạng</span>
            <span>Giá (VNĐ)</span>
            <span>Số lượng</span>
            <span>Tối đa/đơn</span>
          </div>
          {tickets.map((ticket, index) => (
            <div key={ticket.id ?? `new-${index}`} className="grid grid-cols-2 gap-2 sm:grid-cols-[1fr_120px_90px_90px_32px]">
              <input required placeholder="VD: VIP" value={ticket.name} onChange={(e) => setTicket(index, { name: e.target.value })} className={`${inputClass} col-span-2 sm:col-span-1`} />
              <input required type="number" min={0} value={ticket.price} onChange={(e) => setTicket(index, { price: Number(e.target.value) })} className={inputClass} aria-label="Giá" />
              <input required type="number" min={Math.max(1, ticket.sold)} value={ticket.quota} onChange={(e) => setTicket(index, { quota: Number(e.target.value) })} className={inputClass} aria-label="Số lượng" title={ticket.sold ? `Đã bán ${ticket.sold}` : undefined} />
              <input required type="number" min={1} value={ticket.maxPerOrder} onChange={(e) => setTicket(index, { maxPerOrder: Number(e.target.value) })} className={inputClass} aria-label="Tối đa mỗi đơn" />
              {/* Existing ticket types may already be sold, so only new rows can be removed. */}
              {ticket.id === undefined && tickets.length > 1 ? (
                <button type="button" onClick={() => setTickets((rows) => rows.filter((_, i) => i !== index))} className="rounded-lg text-slate-400 hover:bg-rose-50 hover:text-rose-600" aria-label="Bỏ hạng vé">
                  ✕
                </button>
              ) : (
                <span className="self-center text-[11px] text-slate-400">{ticket.sold ? `Đã bán ${ticket.sold}` : ''}</span>
              )}
            </div>
          ))}
        </div>
      </div>

      {error && <Notice kind="error">{error}</Notice>}
      <div className="flex justify-end gap-2">
        <button type="button" onClick={onClose} className="rounded-lg border border-slate-300 px-4 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50">
          Huỷ
        </button>
        <button disabled={save.isPending} className="rounded-lg bg-brand-600 px-4 py-2 text-sm font-semibold text-white hover:bg-brand-700 disabled:opacity-60">
          {save.isPending ? 'Đang lưu...' : initial ? 'Lưu thay đổi' : 'Gửi duyệt'}
        </button>
      </div>
    </form>
  )
}
