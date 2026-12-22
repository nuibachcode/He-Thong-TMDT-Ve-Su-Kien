import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, useLocation } from 'react-router-dom'
import { useAuth } from '../features/auth/auth-context'
import { getErrorMessage, getReviewEligibility, listReviews, submitReview } from '../lib/api'
import { formatDateTime } from '../lib/format'

const MAX_COMMENT = 1000

function Stars({ value, className = '' }: { value: number; className?: string }) {
  return (
    <span className={`text-amber-500 ${className}`} aria-label={`${value} trên 5 sao`}>
      {'★'.repeat(value)}
      <span className="text-slate-300">{'★'.repeat(5 - value)}</span>
    </span>
  )
}

/**
 * Reviews for an event or tour. Anyone can read them; only a customer with a paid booking for
 * something that already took place can write one. The server decides and says why not.
 */
export default function ReviewSection({ targetType, targetId }: { targetType: 'EVENT' | 'TOUR'; targetId: number }) {
  const { user } = useAuth()
  const location = useLocation()
  const client = useQueryClient()
  const [rating, setRating] = useState(5)
  const [comment, setComment] = useState('')
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [editing, setEditing] = useState(false)

  const reviews = useQuery({
    queryKey: ['reviews', targetType, targetId],
    queryFn: () => listReviews(targetType, targetId),
    enabled: !!targetId,
  })

  const eligibility = useQuery({
    queryKey: ['review-eligibility', targetType, targetId, user?.id],
    queryFn: () => getReviewEligibility(targetType, targetId),
    enabled: !!targetId && user?.role === 'CUSTOMER',
  })

  const send = useMutation({
    mutationFn: () => submitReview({ targetType, targetId, rating, comment }),
    onSuccess: () => {
      setComment('')
      setError('')
      setEditing(false)
      setNotice('Cảm ơn bạn đã chia sẻ trải nghiệm!')
      client.invalidateQueries({ queryKey: ['reviews', targetType, targetId] })
      client.invalidateQueries({ queryKey: ['review-eligibility', targetType, targetId] })
    },
    onError: (err) => setError(getErrorMessage(err)),
  })

  const mine = eligibility.data?.mine
  const startEdit = () => {
    if (mine) {
      setRating(mine.rating)
      setComment(mine.comment ?? '')
    }
    setNotice('')
    setEditing(true)
  }

  const summary = reviews.data
  const counts = [5, 4, 3, 2, 1].map((star) => ({
    star,
    count: summary?.items.filter((item) => item.rating === star).length ?? 0,
  }))

  const renderComposer = () => {
    if (!user) {
      return (
        <p className="mt-4 rounded-xl bg-slate-50 p-4 text-sm text-slate-600">
          Đã tham gia?{' '}
          <Link to="/login" state={{ from: location.pathname }} className="font-semibold text-brand-700 hover:underline">
            Đăng nhập
          </Link>{' '}
          bằng tài khoản đã mua để viết đánh giá.
        </p>
      )
    }
    if (user.role !== 'CUSTOMER') {
      return (
        <p className="mt-4 rounded-xl bg-slate-50 p-4 text-sm text-slate-500">
          Chỉ khách hàng đã mua và trải nghiệm mới viết được đánh giá.
        </p>
      )
    }
    if (eligibility.isLoading) return null
    if (eligibility.isError) {
      return <p className="mt-4 text-sm text-rose-600">{getErrorMessage(eligibility.error)}</p>
    }
    if (!eligibility.data?.canReview) {
      return (
        <p className="mt-4 rounded-xl border border-amber-200 bg-amber-50 p-4 text-sm text-amber-800">
          {eligibility.data?.reason}
        </p>
      )
    }
    if (mine && !editing) {
      return (
        <div className="mt-4 flex flex-wrap items-center justify-between gap-3 rounded-xl bg-emerald-50 p-4 text-sm text-emerald-800">
          <span>
            Bạn đã đánh giá <Stars value={mine.rating} /> cho {targetType === 'EVENT' ? 'sự kiện' : 'tour'} này.
          </span>
          <button onClick={startEdit} className="rounded-lg border border-emerald-300 px-3 py-1.5 text-xs font-semibold hover:bg-emerald-100">
            Sửa đánh giá
          </button>
        </div>
      )
    }
    return (
      <form
        className="mt-4 space-y-3 rounded-xl bg-slate-50 p-4"
        onSubmit={(e) => {
          e.preventDefault()
          setError('')
          send.mutate()
        }}
      >
        <p className="text-sm font-medium text-slate-800">
          {mine ? 'Sửa đánh giá của bạn' : 'Bạn đã trải nghiệm, hãy chia sẻ cảm nhận'}
        </p>
        <div className="flex items-center gap-1 text-sm" role="radiogroup" aria-label="Số sao">
          {[1, 2, 3, 4, 5].map((star) => (
            <button
              key={star}
              type="button"
              role="radio"
              aria-checked={star === rating}
              aria-label={`${star} sao`}
              onClick={() => setRating(star)}
              className={`text-2xl leading-none ${star <= rating ? 'text-amber-500' : 'text-slate-300'}`}
            >
              ★
            </button>
          ))}
        </div>
        <textarea
          rows={3}
          value={comment}
          maxLength={MAX_COMMENT}
          onChange={(e) => setComment(e.target.value)}
          placeholder="Điều bạn thích, điều chưa ổn để người sau tham khảo..."
          className="w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm"
        />
        {error && <p className="text-xs text-rose-600">{error}</p>}
        <div className="flex gap-2">
          <button
            type="submit"
            disabled={send.isPending}
            className="rounded-lg bg-brand-600 px-4 py-2 text-xs font-semibold text-white disabled:opacity-60"
          >
            {send.isPending ? 'Đang gửi...' : mine ? 'Lưu đánh giá' : 'Gửi đánh giá'}
          </button>
          {mine && (
            <button type="button" onClick={() => setEditing(false)} className="rounded-lg px-3 py-2 text-xs text-slate-600 hover:bg-slate-100">
              Huỷ
            </button>
          )}
        </div>
      </form>
    )
  }

  return (
    <section id="danh-gia" className="mt-8 scroll-mt-20 rounded-2xl border border-slate-200 bg-white p-6">
      <h2 className="text-lg font-semibold text-slate-900">Đánh giá từ người đã tham gia</h2>

      {summary && summary.totalReviews > 0 && (
        <div className="mt-4 grid gap-4 sm:grid-cols-[160px_1fr]">
          <div className="text-center sm:text-left">
            <p className="text-4xl font-bold text-slate-900">{summary.averageRating.toFixed(1)}</p>
            <Stars value={Math.round(summary.averageRating)} />
            <p className="mt-1 text-xs text-slate-500">{summary.totalReviews} đánh giá đã xác thực</p>
          </div>
          <div className="space-y-1">
            {counts.map(({ star, count }) => (
              <div key={star} className="flex items-center gap-2 text-xs text-slate-600">
                <span className="w-8">{star} ★</span>
                <span className="h-2 flex-1 overflow-hidden rounded-full bg-slate-100">
                  <span
                    className="block h-full rounded-full bg-amber-400"
                    style={{ width: `${summary.totalReviews ? (count / summary.totalReviews) * 100 : 0}%` }}
                  />
                </span>
                <span className="w-6 text-right">{count}</span>
              </div>
            ))}
          </div>
        </div>
      )}

      {notice && <p className="mt-4 rounded-xl bg-emerald-50 p-3 text-sm text-emerald-700">{notice}</p>}
      {renderComposer()}

      <div className="mt-4 space-y-3">
        {summary?.items.length === 0 && (
          <p className="text-sm text-slate-500">Chưa có đánh giá nào. Đánh giá chỉ đến từ khách đã mua và tham gia.</p>
        )}
        {summary?.items.map((item) => (
          <article key={item.id} className="border-t border-slate-100 pt-3 text-sm">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <span className="font-medium text-slate-800">
                {item.userName}
                <span className="ml-2 rounded bg-emerald-50 px-1.5 py-0.5 text-[10px] font-semibold text-emerald-700">
                  Đã tham gia
                </span>
              </span>
              <span className="text-xs text-slate-400">{formatDateTime(item.createdAt)}</span>
            </div>
            <Stars value={item.rating} className="text-xs" />
            {item.comment && <p className="mt-1 leading-relaxed text-slate-600">{item.comment}</p>}
          </article>
        ))}
      </div>
    </section>
  )
}
