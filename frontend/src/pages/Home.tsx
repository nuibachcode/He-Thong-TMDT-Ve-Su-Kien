import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { useAuth } from '../features/auth/auth-context'
import { getRecommendations, saveInterests } from '../lib/api'
import { formatCurrency } from '../lib/format'
import { itemTypeLabel } from '../lib/labels'

const INTEREST_OPTIONS = ['âm nhạc', 'biển đảo', 'núi', 'ẩm thực', 'nghỉ dưỡng', 'khám phá', 'gia đình']
const INTEREST_KEY = 'tmdt_interests'
const DESTINATIONS = ['Đà Lạt', 'Phú Quốc', 'Hà Giang', 'Hội An']
const EVENT_TOPICS = [
  ['music', 'Âm nhạc', '🎵'],
  ['theater', 'Sân khấu', '🎭'],
  ['workshop', 'Workshop', '📷'],
  ['sport', 'Thể thao', '🏃'],
] as const

function readInterests(): string[] {
  try {
    const raw = localStorage.getItem(INTEREST_KEY)
    return raw ? (JSON.parse(raw) as string[]) : []
  } catch {
    return []
  }
}

export default function Home() {
  const { user } = useAuth()
  const queryClient = useQueryClient()
  const [interests, setInterests] = useState<string[]>(readInterests)
  const navigate = useNavigate()
  const [keyword, setKeyword] = useState('')
  const recommendations = useQuery({
    queryKey: ['recommendations', user?.id ?? 'guest', interests.join(',')],
    queryFn: () => getRecommendations(4, interests),
  })
  const save = useMutation({
    mutationFn: saveInterests,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['recommendations'] }),
  })

  const toggleInterest = (value: string) => {
    const next = interests.includes(value)
      ? interests.filter((item) => item !== value)
      : [...interests, value]
    setInterests(next)
    localStorage.setItem(INTEREST_KEY, JSON.stringify(next))
    if (user) {
      save.mutate(next)
    }
  }

  return (
    <div>
      <section className="bg-gradient-to-br from-slate-900 via-brand-700 to-brand-500 text-white">
        <div className="mx-auto grid max-w-6xl gap-10 px-4 py-16 md:grid-cols-2 md:py-24">
          <div>
            <span className="inline-flex items-center gap-2 rounded-full bg-white/10 px-3 py-1 text-xs font-medium ring-1 ring-white/20">
              Vé sự kiện · Tour du lịch · Trợ lý AI
            </span>
            <h1 className="mt-5 text-4xl font-bold leading-tight md:text-5xl">
              Vé sự kiện và tour du lịch, gợi ý bởi AI hiểu dữ liệu của bạn
            </h1>
            <p className="mt-4 max-w-xl text-white/80">
              Đặt vé hòa nhạc, sân khấu, workshop và tour khắp Việt Nam trong vài phút. Trợ lý AI trả lời
              mọi thắc mắc về lịch trình, giá và chính sách, kèm nguồn rõ ràng.
            </p>
            <div className="mt-8 flex flex-wrap gap-3">
              <Link to="/events" className="rounded-xl bg-white px-5 py-3 font-semibold text-brand-700 hover:bg-brand-50">
                Khám phá sự kiện
              </Link>
              <Link
                to="/chat"
                className="rounded-xl border border-white/40 px-5 py-3 font-semibold text-white hover:bg-white/10"
              >
                Hỏi trợ lý AI
              </Link>
              {!user && (
                <Link to="/register" className="rounded-xl px-5 py-3 font-semibold text-white/90 underline-offset-4 hover:underline">
                  Tạo tài khoản →
                </Link>
              )}
            </div>
          </div>

          <div className="rounded-2xl bg-white/10 p-6 ring-1 ring-white/20 backdrop-blur">
            <h2 className="text-lg font-semibold">Bạn muốn đi đâu, xem gì?</h2>
            <form
              className="mt-4 flex gap-2"
              onSubmit={(e) => {
                e.preventDefault()
                const value = keyword.trim()
                navigate(value ? `/tours?q=${encodeURIComponent(value)}` : '/tours')
              }}
            >
              <input
                value={keyword}
                onChange={(e) => setKeyword(e.target.value)}
                placeholder="Đà Lạt, Phú Quốc, Hà Giang..."
                aria-label="Tìm tour theo điểm đến"
                className="min-w-0 flex-1 rounded-xl border-0 bg-white px-4 py-3 text-slate-900 placeholder:text-slate-400 outline-none ring-2 ring-transparent focus:ring-brand-300"
              />
              <button className="rounded-xl bg-white px-4 py-3 font-semibold text-brand-700 hover:bg-brand-50">Tìm</button>
            </form>

            <p className="mt-6 text-xs font-semibold uppercase tracking-wide text-white/60">Điểm đến nổi bật</p>
            <div className="mt-2 flex flex-wrap gap-2">
              {DESTINATIONS.map((place) => (
                <Link
                  key={place}
                  to={`/tours?q=${encodeURIComponent(place)}`}
                  className="rounded-full bg-white/10 px-3 py-1.5 text-sm ring-1 ring-white/20 hover:bg-white/20"
                >
                  {place}
                </Link>
              ))}
            </div>

            <p className="mt-5 text-xs font-semibold uppercase tracking-wide text-white/60">Sự kiện theo chủ đề</p>
            <div className="mt-2 grid grid-cols-2 gap-2">
              {EVENT_TOPICS.map(([value, label, icon]) => (
                <Link
                  key={value}
                  to={`/events?category=${value}`}
                  className="flex items-center gap-2 rounded-xl bg-slate-950/30 px-3 py-2.5 text-sm hover:bg-slate-950/50"
                >
                  <span aria-hidden>{icon}</span>
                  {label}
                </Link>
              ))}
            </div>
          </div>
        </div>
      </section>

      <section className="mx-auto max-w-6xl px-4 py-14">
        <div className="flex flex-wrap items-end justify-between gap-3">
          <h2 className="text-2xl font-bold text-slate-900">
            {user ? `Gợi ý cho ${user.fullName.split(' ')[0]}` : 'Sự kiện & tour đang được quan tâm'}
          </h2>
          <Link to="/events" className="text-sm font-medium text-brand-700 hover:underline">
            Xem tất cả →
          </Link>
        </div>

        <div className="mt-4 flex flex-wrap items-center gap-2">
          <span className="text-sm text-slate-500">Sở thích của bạn:</span>
          {INTEREST_OPTIONS.map((option) => (
            <button
              key={option}
              onClick={() => toggleInterest(option)}
              className={`rounded-full border px-3 py-1 text-xs font-medium transition ${
                interests.includes(option)
                  ? 'border-brand-500 bg-brand-50 text-brand-700'
                  : 'border-slate-300 text-slate-600 hover:bg-slate-50'
              }`}
            >
              {option}
            </button>
          ))}
        </div>

        {recommendations.isLoading && <p className="mt-4 text-slate-500">Đang tải gợi ý...</p>}
        {recommendations.isError && (
          <p className="mt-4 text-sm text-rose-600">Chưa tải được gợi ý lúc này, vui lòng thử lại sau.</p>
        )}
        <div className="mt-6 grid gap-5 sm:grid-cols-2 lg:grid-cols-4">
          {recommendations.data?.map((item) => (
            <Link
              key={`${item.type}-${item.id}`}
              to={item.url}
              className="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-sm transition hover:-translate-y-0.5 hover:shadow-md"
            >
              <div className="relative">
                <img
                  src={item.coverImageUrl}
                  alt={item.title}
                  className="h-32 w-full bg-slate-200 object-cover"
                  loading="lazy"
                />
                <span className="absolute left-3 top-3 rounded-full bg-slate-900/80 px-2 py-0.5 text-[10px] font-semibold uppercase tracking-wide text-white">
                  {itemTypeLabel(item.type)}
                </span>
              </div>
              <div className="p-4">
                <p className="text-xs font-medium uppercase tracking-wide text-brand-600">{item.subtitle}</p>
                <h3 className="mt-1 line-clamp-2 text-sm font-semibold text-slate-900">{item.title}</h3>
                <p className="mt-2 text-sm font-bold text-brand-700">{formatCurrency(item.price)}</p>
                <p className="mt-1 line-clamp-1 text-xs text-slate-500">{item.reason}</p>
              </div>
            </Link>
          ))}
        </div>
      </section>

      <section className="border-t border-slate-200 bg-white">
        <div className="mx-auto grid max-w-6xl gap-6 px-4 py-14 md:grid-cols-3">
          {[
            ['🎟️', 'Đặt vé & tour một luồng', 'Giữ chỗ 10 phút, áp mã giảm giá, thanh toán nhanh và nhận vé QR ngay.'],
            ['🤖', 'AI trả lời có nguồn', 'Hỏi về lịch trình, giá vé, chính sách hủy — trả lời từ dữ liệu TicketGo, kèm nguồn để bạn kiểm chứng.'],
            ['📊', 'Dành cho nhà tổ chức', 'Tự đăng bán sự kiện và tour, soát vé QR, theo dõi doanh thu theo thời gian thực.'],
          ].map(([icon, title, body]) => (
            <article key={title} className="rounded-2xl border border-slate-200 p-6">
              <div className="text-3xl">{icon}</div>
              <h3 className="mt-3 font-semibold text-slate-900">{title}</h3>
              <p className="mt-2 text-sm leading-relaxed text-slate-600">{body}</p>
            </article>
          ))}
        </div>
      </section>
    </div>
  )
}
