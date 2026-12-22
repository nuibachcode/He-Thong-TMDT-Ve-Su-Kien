import { useMutation, useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { Dialog, Field, Notice, inputClass } from '../../components/ui'
import { aiDescribe, createTour, getErrorMessage, orgTour, updateTour } from '../../lib/api'
import type { OrgTourDetail, TourPayload } from '../../lib/api'
import { todayInVietnam } from '../../lib/datetime'

type ScheduleRow = { id?: number; departureDate: string; returnDate?: string; price: number; seatsTotal: number; sold: number }

/** Create a new tour, or load an existing one and edit every field (id given). */
export default function TourEditor({ id, onClose, onSaved }: { id?: number; onClose: () => void; onSaved: (message: string) => void }) {
  const detail = useQuery({ queryKey: ['org-tour', id], queryFn: () => orgTour(id as number), enabled: id !== undefined })

  return (
    <Dialog title={id ? 'Sửa tour' : 'Tạo tour mới'} onClose={onClose}>
      {id && detail.isLoading && <p className="text-sm text-slate-500">Đang tải...</p>}
      {id && detail.isError && <Notice kind="error">{getErrorMessage(detail.error)}</Notice>}
      {(!id || detail.data) && <TourForm initial={detail.data} onClose={onClose} onSaved={onSaved} />}
    </Dialog>
  )
}

const lines = (values?: string[]) => (values ?? []).join('\n')

function TourForm({ initial, onClose, onSaved }: { initial?: OrgTourDetail; onClose: () => void; onSaved: (message: string) => void }) {
  const [form, setForm] = useState({
    title: initial?.title ?? '',
    destination: initial?.destination ?? '',
    departureCity: initial?.departureCity ?? 'TP. Hồ Chí Minh',
    durationDays: initial?.durationDays ?? 3,
    durationNights: initial?.durationNights ?? 2,
    basePrice: initial?.basePrice ?? 2500000,
    coverImageUrl: initial?.coverImageUrl ?? '',
    description: initial?.description ?? '',
    highlights: lines(initial?.highlights),
    included: lines(initial?.included),
    excluded: lines(initial?.excluded),
  })
  const [schedules, setSchedules] = useState<ScheduleRow[]>(initial?.schedules.map((s) => ({ ...s })) ?? [])
  const [interests, setInterests] = useState('biển, ẩm thực')
  const [error, setError] = useState('')
  const today = todayInVietnam()

  const describe = useMutation({
    mutationFn: () => aiDescribe({ destination: form.destination.trim(), days: Number(form.durationDays), interests }),
    onSuccess: (result) => setForm((prev) => ({ ...prev, description: result.description })),
    onError: (err) => setError(getErrorMessage(err)),
  })

  const save = useMutation({
    mutationFn: () => {
      const payload: TourPayload = {
        ...form,
        title: form.title.trim(),
        durationDays: Number(form.durationDays),
        durationNights: Number(form.durationNights),
        basePrice: Number(form.basePrice),
        schedules: schedules.map((s) => ({
          departureDate: s.departureDate,
          returnDate: s.returnDate || undefined,
          price: Number(s.price),
          seatsTotal: Number(s.seatsTotal),
        })),
      }
      if (initial) return updateTour(initial.id, payload)
      return createTour({
        ...payload,
        title: form.title.trim(),
        destination: form.destination,
        departureCity: form.departureCity,
        durationDays: Number(form.durationDays),
        durationNights: Number(form.durationNights),
        basePrice: Number(form.basePrice),
        schedules: payload.schedules ?? [],
      })
    },
    onSuccess: (saved) =>
      onSaved(
        !initial
          ? 'Đã gửi tour, quản trị viên sẽ duyệt trước khi mở bán.'
          : saved.status === 'PENDING'
            ? 'Đã lưu. Thay đổi cần quản trị viên duyệt lại trước khi hiển thị.'
            : 'Đã lưu thay đổi.',
      ),
    onError: (err) => setError(getErrorMessage(err)),
  })

  const setSchedule = (index: number, patch: Partial<ScheduleRow>) =>
    setSchedules((rows) => rows.map((row, i) => (i === index ? { ...row, ...patch } : row)))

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
          Tour đang bán. Đổi thông tin chính, giá hoặc lịch khởi hành sẽ tạm ẩn tour để quản trị viên duyệt lại.
        </p>
      )}
      <div className="grid gap-3 sm:grid-cols-2">
        <div className="sm:col-span-2">
          <Field label="Tên tour">
            <input required maxLength={200} value={form.title} onChange={(e) => setForm({ ...form, title: e.target.value })} className={inputClass} />
          </Field>
        </div>
        <Field label="Điểm đến">
          <input required value={form.destination} onChange={(e) => setForm({ ...form, destination: e.target.value })} className={inputClass} />
        </Field>
        <Field label="Khởi hành từ">
          <input required value={form.departureCity} onChange={(e) => setForm({ ...form, departureCity: e.target.value })} className={inputClass} />
        </Field>
        <div className="grid grid-cols-3 gap-2 sm:col-span-2">
          <Field label="Số ngày">
            <input required type="number" min={1} value={form.durationDays} onChange={(e) => setForm({ ...form, durationDays: Number(e.target.value), durationNights: Math.max(0, Number(e.target.value) - 1) })} className={inputClass} />
          </Field>
          <Field label="Số đêm">
            <input required type="number" min={0} value={form.durationNights} onChange={(e) => setForm({ ...form, durationNights: Number(e.target.value) })} className={inputClass} />
          </Field>
          <Field label="Giá từ (VNĐ)">
            <input required type="number" min={0} value={form.basePrice} onChange={(e) => setForm({ ...form, basePrice: Number(e.target.value) })} className={inputClass} />
          </Field>
        </div>
        <div className="sm:col-span-2">
          <Field label="Ảnh bìa (URL)">
            <input value={form.coverImageUrl} onChange={(e) => setForm({ ...form, coverImageUrl: e.target.value })} placeholder="https://..." className={inputClass} />
          </Field>
        </div>
        <div className="sm:col-span-2">
          <Field label="Mô tả">
            <textarea rows={5} value={form.description} onChange={(e) => setForm({ ...form, description: e.target.value })} className={inputClass} />
          </Field>
          <div className="mt-2 flex flex-wrap items-center gap-2 rounded-lg bg-brand-50 p-2">
            <span className="text-xs text-brand-800">Viết mô tả bằng AI theo sở thích:</span>
            <input value={interests} onChange={(e) => setInterests(e.target.value)} className="min-w-0 flex-1 rounded-lg border border-brand-100 bg-white px-2 py-1 text-xs" />
            <button
              type="button"
              disabled={describe.isPending || !form.destination.trim()}
              onClick={() => describe.mutate()}
              className="rounded-lg bg-brand-600 px-3 py-1 text-xs font-semibold text-white disabled:opacity-50"
            >
              {describe.isPending ? 'Đang viết...' : '✨ Gợi ý mô tả'}
            </button>
          </div>
        </div>
        <Field label="Điểm nổi bật" hint="Mỗi dòng một ý">
          <textarea rows={3} value={form.highlights} onChange={(e) => setForm({ ...form, highlights: e.target.value })} className={inputClass} />
        </Field>
        <Field label="Bao gồm" hint="Mỗi dòng một ý">
          <textarea rows={3} value={form.included} onChange={(e) => setForm({ ...form, included: e.target.value })} className={inputClass} />
        </Field>
        <div className="sm:col-span-2">
          <Field label="Không bao gồm" hint="Mỗi dòng một ý">
            <textarea rows={2} value={form.excluded} onChange={(e) => setForm({ ...form, excluded: e.target.value })} className={inputClass} />
          </Field>
        </div>
      </div>

      <div>
        <div className="flex items-center justify-between">
          <p className="text-sm font-medium text-slate-700">Lịch khởi hành</p>
          <button
            type="button"
            onClick={() => setSchedules((rows) => [...rows, { departureDate: '', price: Number(form.basePrice), seatsTotal: 20, sold: 0 }])}
            className="text-xs font-semibold text-brand-700 hover:underline"
          >
            + Thêm lịch
          </button>
        </div>
        {schedules.length === 0 && <p className="mt-2 text-xs text-slate-500">Chưa có lịch. Thêm ít nhất một lịch để khách đặt được.</p>}
        <div className="mt-2 space-y-2">
          {schedules.map((schedule, index) => (
            <div key={schedule.id ?? `new-${index}`} className="grid grid-cols-2 gap-2 sm:grid-cols-[1fr_1fr_120px_90px_32px]">
              <input required type="date" min={schedule.id ? undefined : today} value={schedule.departureDate} onChange={(e) => setSchedule(index, { departureDate: e.target.value })} className={inputClass} aria-label="Ngày đi" />
              <input type="date" value={schedule.returnDate ?? ''} onChange={(e) => setSchedule(index, { returnDate: e.target.value })} className={inputClass} aria-label="Ngày về" />
              <input required type="number" min={0} value={schedule.price} onChange={(e) => setSchedule(index, { price: Number(e.target.value) })} className={inputClass} aria-label="Giá" />
              <input required type="number" min={Math.max(1, schedule.sold)} value={schedule.seatsTotal} onChange={(e) => setSchedule(index, { seatsTotal: Number(e.target.value) })} className={inputClass} aria-label="Số chỗ" />
              {schedule.id === undefined ? (
                <button type="button" onClick={() => setSchedules((rows) => rows.filter((_, i) => i !== index))} className="rounded-lg text-slate-400 hover:bg-rose-50 hover:text-rose-600" aria-label="Bỏ lịch">
                  ✕
                </button>
              ) : (
                <span className="self-center text-[11px] text-slate-400">{schedule.sold ? `Đã đặt ${schedule.sold}` : ''}</span>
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
