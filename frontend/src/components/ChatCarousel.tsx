import { useQuery } from '@tanstack/react-query'
import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { listEvents, listTours } from '../lib/api'
import type { Citation, EventCard, TourCard } from '../lib/api'
import { formatCurrency, formatDateTime } from '../lib/format'

const MAX_CARDS = 5

type Card =
  | { kind: 'TOUR'; key: string; to: string; data: TourCard }
  | { kind: 'EVENT'; key: string; to: string; data: EventCard }

/** TOUR/EVENT citations, deduped by type + id, ordered by score, capped. */
function pickCardCitations(citations: Citation[] | undefined): Citation[] {
  if (!citations) return []
  const seen = new Set<string>()
  return [...citations]
    .filter((c) => c.sourceType === 'TOUR' || c.sourceType === 'EVENT')
    .sort((a, b) => b.score - a.score)
    .filter((c) => {
      const key = `${c.sourceType}-${c.sourceId ?? c.url ?? c.title}`
      if (seen.has(key)) return false
      seen.add(key)
      return true
    })
    .slice(0, MAX_CARDS)
}

const slugFromUrl = (url?: string) => url?.split('?')[0].split('/').filter(Boolean).pop()

function Cover({ src, alt }: { src?: string; alt: string }) {
  const [failed, setFailed] = useState(false)
  if (!src || failed) {
    return (
      <div className="grid h-24 place-items-center bg-gradient-to-br from-brand-50 to-slate-100 text-2xl" aria-hidden="true">
        🎫
      </div>
    )
  }
  return <img src={src} alt={alt} loading="lazy" onError={() => setFailed(true)} className="h-24 w-full object-cover" />
}

export default function ChatCarousel({
  citations,
  refused,
  compact = false,
}: {
  citations?: Citation[]
  refused?: boolean
  compact?: boolean
}) {
  const picked = useMemo(() => pickCardCitations(citations), [citations])
  const needTours = !refused && picked.some((c) => c.sourceType === 'TOUR')
  const needEvents = !refused && picked.some((c) => c.sourceType === 'EVENT')

  const tours = useQuery({ queryKey: ['tours', ''], queryFn: () => listTours(), enabled: needTours })
  const events = useQuery({ queryKey: ['events', '', ''], queryFn: () => listEvents(), enabled: needEvents })

  const cards = useMemo(() => {
    const result: Card[] = []
    for (const c of picked) {
      const slug = slugFromUrl(c.url)
      if (c.sourceType === 'TOUR') {
        const t = tours.data?.find((x) => x.id === c.sourceId) ?? tours.data?.find((x) => !!slug && x.slug === slug)
        if (t) result.push({ kind: 'TOUR', key: `TOUR-${t.id}`, to: `/tours/${t.slug}`, data: t })
      } else {
        const e = events.data?.find((x) => x.id === c.sourceId) ?? events.data?.find((x) => !!slug && x.slug === slug)
        if (e) result.push({ kind: 'EVENT', key: `EVENT-${e.id}`, to: `/events/${e.slug}`, data: e })
      }
    }
    return result
  }, [picked, tours.data, events.data])

  const scroller = useRef<HTMLDivElement>(null)
  const [scrollable, setScrollable] = useState(false)

  const measure = useCallback(() => {
    const el = scroller.current
    if (el) setScrollable(el.scrollWidth > el.clientWidth + 1)
  }, [])

  useEffect(() => {
    measure()
    window.addEventListener('resize', measure)
    return () => window.removeEventListener('resize', measure)
  }, [measure, cards])

  if (cards.length === 0) return null

  const scrollBy = (dir: 1 | -1) => {
    const el = scroller.current
    if (el) el.scrollBy({ left: dir * el.clientWidth * 0.8, behavior: 'smooth' })
  }

  const cardWidth = compact ? 'w-48' : 'w-56'

  return (
    <div className="relative mt-2 text-left" role="region" aria-label="Gợi ý tour và sự kiện phù hợp">
      <div
        ref={scroller}
        tabIndex={0}
        className="flex snap-x snap-mandatory gap-3 overflow-x-auto scroll-smooth pb-2 outline-none focus-visible:ring-2 focus-visible:ring-brand-500"
      >
        {cards.map((card) => (
          <article
            key={card.key}
            className={`${cardWidth} relative shrink-0 snap-start overflow-hidden rounded-xl border border-slate-200 bg-white shadow-sm transition hover:shadow-md`}
          >
            <Cover src={card.data.coverImageUrl} alt={card.data.title} />
            <div className="space-y-1 p-3">
              <span className="rounded bg-brand-50 px-1.5 py-0.5 text-[10px] font-semibold text-brand-700">
                {card.kind === 'TOUR' ? 'Tour' : 'Sự kiện'}
              </span>
              <h4 className="line-clamp-2 text-sm font-semibold text-slate-900">
                <Link to={card.to} className="after:absolute after:inset-0 focus:outline-none focus-visible:after:ring-2 focus-visible:after:ring-brand-500">
                  {card.data.title}
                </Link>
              </h4>
              {card.kind === 'TOUR' ? (
                <>
                  <p className="truncate text-xs text-slate-500">{card.data.destination}</p>
                  <p className="text-xs text-slate-500">
                    {card.data.durationDays} ngày {card.data.durationNights} đêm
                  </p>
                  <p className="text-sm font-bold text-brand-700">{formatCurrency(card.data.basePrice)}</p>
                </>
              ) : (
                <>
                  <p className="truncate text-xs text-slate-500">
                    {[card.data.venueName, card.data.city].filter(Boolean).join(', ') || '—'}
                  </p>
                  <p className="text-xs text-slate-500">{formatDateTime(card.data.startAt)}</p>
                  <p className="text-sm font-bold text-brand-700">Từ {formatCurrency(card.data.minPrice)}</p>
                </>
              )}
              <span className="inline-block pt-1 text-xs font-medium text-brand-600">Xem chi tiết →</span>
            </div>
          </article>
        ))}
      </div>
      {scrollable && (
        <>
          <button
            type="button"
            onClick={() => scrollBy(-1)}
            aria-label="Xem thẻ trước"
            className="absolute left-1 top-1/3 grid size-8 place-items-center rounded-full bg-white/95 text-slate-700 shadow ring-1 ring-slate-200 hover:bg-white"
          >
            ‹
          </button>
          <button
            type="button"
            onClick={() => scrollBy(1)}
            aria-label="Xem thẻ tiếp theo"
            className="absolute right-1 top-1/3 grid size-8 place-items-center rounded-full bg-white/95 text-slate-700 shadow ring-1 ring-slate-200 hover:bg-white"
          >
            ›
          </button>
        </>
      )}
    </div>
  )
}
