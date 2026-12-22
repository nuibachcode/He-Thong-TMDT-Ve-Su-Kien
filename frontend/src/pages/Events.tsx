import CoverImage from '../components/CoverImage'
import { RatingBadge } from '../components/ui'
import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { getErrorMessage, listEvents, listPastEvents } from '../lib/api'
import { categoryLabel } from '../lib/labels'
import { formatCurrency, formatDateTime } from '../lib/format'

const categories = [
  { value: '', label: 'Tất cả' },
  { value: 'music', label: 'Âm nhạc' },
  { value: 'theater', label: 'Sân khấu' },
  { value: 'workshop', label: 'Workshop' },
  { value: 'sport', label: 'Thể thao' },
]

export default function Events() {
  const [params] = useSearchParams()
  const [q, setQ] = useState(() => params.get('q') ?? '')
  const [category, setCategory] = useState(() => params.get('category') ?? '')
  const [search, setSearch] = useState(() => params.get('q') ?? '')

  const events = useQuery({
    queryKey: ['events', search, category],
    queryFn: () => listEvents(search || undefined, category || undefined),
  })
  const past = useQuery({ queryKey: ['events-past'], queryFn: () => listPastEvents(6) })

  return (
    <div className="mx-auto max-w-6xl px-4 py-10">
      <h1 className="text-2xl font-bold text-slate-900">Sự kiện đang mở bán</h1>

      <form
        className="mt-5 flex flex-col gap-3 sm:flex-row"
        onSubmit={(e) => {
          e.preventDefault()
          setSearch(q.trim())
        }}
      >
        <input
          value={q}
          onChange={(e) => setQ(e.target.value)}
          placeholder="Tìm theo tên sự kiện..."
          className="flex-1 rounded-lg border border-slate-300 px-3 py-2 outline-none focus:border-brand-500"
        />
        <select
          value={category}
          onChange={(e) => setCategory(e.target.value)}
          className="rounded-lg border border-slate-300 px-3 py-2"
        >
          {categories.map((c) => (
            <option key={c.value} value={c.value}>
              {c.label}
            </option>
          ))}
        </select>
        <button className="rounded-lg bg-brand-600 px-4 py-2 font-medium text-white hover:bg-brand-700">
          Tìm
        </button>
      </form>

      {events.isLoading && <p className="mt-8 text-slate-500">Đang tải...</p>}
      {events.isError && <p className="mt-8 text-rose-600">{getErrorMessage(events.error)}</p>}
      {events.data?.length === 0 && <p className="mt-8 text-slate-500">Không tìm thấy sự kiện phù hợp.</p>}

      <div className="mt-6 grid gap-6 sm:grid-cols-2 lg:grid-cols-3">
        {events.data?.map((event) => (
          <Link
            key={event.id}
            to={`/events/${event.slug}`}
            className="group overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-sm transition hover:-translate-y-0.5 hover:shadow-md"
          >
            <CoverImage src={event.coverImageUrl} alt={event.title} className="h-40 w-full" />
            <div className="p-4">
              <p className="text-xs font-medium uppercase tracking-wide text-brand-600">{categoryLabel(event.category)}</p>
              <h2 className="mt-1 line-clamp-2 font-semibold text-slate-900 group-hover:text-brand-700">
                {event.title}
              </h2>
              <p className="mt-2 text-sm text-slate-600">{formatDateTime(event.startAt)}</p>
              <p className="text-sm text-slate-600">
                {event.venueName} {event.city ? `· ${event.city}` : ''}
              </p>
              <div className="mt-3 flex items-center justify-between gap-2">
                <p className="font-bold text-brand-700">Từ {formatCurrency(event.minPrice)}</p>
                <RatingBadge average={event.averageRating} count={event.reviewCount} />
              </div>
            </div>
          </Link>
        ))}
      </div>

      {!!past.data?.length && (
        <section className="mt-14">
          <h2 className="text-xl font-bold text-slate-900">Sự kiện đã diễn ra</h2>
          <p className="mt-1 text-sm text-slate-600">
            Xem cảm nhận thật của người đã tham gia. Chỉ khách đã mua vé và có mặt mới viết được đánh giá.
          </p>
          <div className="mt-5 grid gap-5 sm:grid-cols-2 lg:grid-cols-3">
            {past.data.map((event) => (
              <Link
                key={event.id}
                to={`/events/${event.slug}#danh-gia`}
                className="group flex gap-3 rounded-2xl border border-slate-200 bg-white p-3 transition hover:shadow-md"
              >
                <CoverImage src={event.coverImageUrl} alt={event.title} className="size-20 shrink-0 rounded-xl" />
                <div className="min-w-0">
                  <span className="rounded bg-slate-100 px-1.5 py-0.5 text-[10px] font-semibold text-slate-600">Đã diễn ra</span>
                  <h3 className="mt-1 line-clamp-2 text-sm font-semibold text-slate-900 group-hover:text-brand-700">{event.title}</h3>
                  <p className="text-xs text-slate-500">{formatDateTime(event.startAt)}</p>
                  <RatingBadge average={event.averageRating} count={event.reviewCount} className="mt-1" />
                </div>
              </Link>
            ))}
          </div>
        </section>
      )}
    </div>
  )
}
