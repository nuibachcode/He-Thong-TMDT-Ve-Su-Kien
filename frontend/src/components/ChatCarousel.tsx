import { useQuery } from '@tanstack/react-query'
import { useEffect, useMemo, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { listEvents, listTours } from '../lib/api'
import type { Citation, EventCard, TourCard } from '../lib/api'
import { formatCurrency, formatDateTime } from '../lib/format'
import CoverImage from './CoverImage'

const MAX_CARDS = 5

type Card =
  | { kind: 'TOUR'; key: string; to: string; data: TourCard }
  | { kind: 'EVENT'; key: string; to: string; data: EventCard }

const slugFromUrl = (url?: string) => url?.split(/[?#]/)[0].split('/').filter(Boolean).pop()

/** TOUR/EVENT citations, best score first, deduped by type + id, capped. */
function pickCardCitations(citations: Citation[] | undefined): Citation[] {
  if (!citations) return []
  const seen = new Set<string>()
  return citations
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

export default function ChatCarousel({ citations, refused }: { citations?: Citation[]; refused?: boolean }) {
  const picked = useMemo(() => pickCardCitations(citations), [citations])
  const needTours = !refused && picked.some((c) => c.sourceType === 'TOUR')
  const needEvents = !refused && picked.some((c) => c.sourceType === 'EVENT')

  // Same keys and fetchers as the unfiltered lists on the Tours / Events pages, so the cache is shared.
  const tours = useQuery({ queryKey: ['tours', ''], queryFn: () => listTours(), enabled: needTours })
  const events = useQuery({ queryKey: ['events', '', ''], queryFn: () => listEvents(), enabled: needEvents })

  const cards = useMemo(() => {
    const result: Card[] = []
    for (const c of picked) {
      const slug = slugFromUrl(c.url)
      if (c.sourceType === 'TOUR') {
        const t =
          tours.data?.find((x) => c.sourceId != null && x.id === c.sourceId) ??
          tours.data?.find((x) => !!slug && x.slug === slug)
        if (t) result.push({ kind: 'TOUR', key: `TOUR-${t.id}`, to: `/tours/${t.slug}`, data: t })
      } else {
        const e =
          events.data?.find((x) => c.sourceId != null && x.id === c.sourceId) ??
          events.data?.find((x) => !!slug && x.slug === slug)
        if (e) result.push({ kind: 'EVENT', key: `EVENT-${e.id}`, to: `/events/${e.slug}`, data: e })
      }
    }
    // A citation can resolve to the same item twice (id and slug paths); keep the first.
    return result.filter((card, i) => result.findIndex((o) => o.key === card.key) === i)
  }, [picked, tours.data, events.data])

  const scroller = useRef<HTMLDivElement>(null)
  const [scrollable, setScrollable] = useState(false)
  const hasCards = cards.length > 0

  useEffect(() => {
    const el = scroller.current
    if (!el) return
    const measure = () => setScrollable(el.scrollWidth > el.clientWidth + 1)
    measure()
    const observer = new ResizeObserver(measure)
    observer.observe(el)
    Array.from(el.children).forEach((child) => observer.observe(child))
    return () => observer.disconnect()
  }, [hasCards, cards])

  if (!hasCards) return null

  const scrollBy = (dir: 1 | -1) => {
    const el = scroller.current
    if (el) el.scrollBy({ left: dir * el.clientWidth * 0.8, behavior: 'smooth' })
  }

  const arrow =
    'absolute top-1/3 grid size-8 place-items-center rounded-full bg-white/95 text-slate-700 shadow ring-1 ring-slate-200 hover:bg-white focus-visible:outline-2 focus-visible:outline-brand-500'

  return (
    <div className="relative mt-2 text-left">
      <div
        ref={scroller}
        tabIndex={0}
        role="region"
        aria-label="Gợi ý tour và sự kiện"
        className="flex snap-x snap-mandatory gap-3 overflow-x-auto scroll-smooth pb-2 outline-none focus-visible:ring-2 focus-visible:ring-brand-500"
      >
        {cards.map((card) => (
          <article
            key={card.key}
            className="relative w-48 shrink-0 snap-start overflow-hidden rounded-xl border border-slate-200 bg-white shadow-sm transition hover:shadow-md"
          >
            {/* Decorative: the title link beside it names the card. alt keeps the visual placeholder text. */}
            <div aria-hidden="true">
              <CoverImage src={card.data.coverImageUrl} alt={card.data.title} className="h-24 w-full" />
            </div>
            <div className="space-y-1 p-3">
              <span className="rounded bg-brand-50 px-1.5 py-0.5 text-[10px] font-semibold text-brand-700">
                {card.kind === 'TOUR' ? 'Tour' : 'Sự kiện'}
              </span>
              <h4 className="line-clamp-2 text-sm font-semibold text-slate-900">
                <Link
                  to={card.to}
                  className="after:absolute after:inset-0 focus:outline-none focus-visible:after:ring-2 focus-visible:after:ring-brand-500"
                >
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
          <button type="button" onClick={() => scrollBy(-1)} aria-label="Xem thẻ trước" className={`${arrow} left-1`}>
            ‹
          </button>
          <button type="button" onClick={() => scrollBy(1)} aria-label="Xem thẻ tiếp theo" className={`${arrow} right-1`}>
            ›
          </button>
        </>
      )}
    </div>
  )
}
