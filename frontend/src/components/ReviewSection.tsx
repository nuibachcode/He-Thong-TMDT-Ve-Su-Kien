import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useAuth } from '../features/auth/auth-context'
import { getErrorMessage, listReviews, submitReview } from '../lib/api'
import { formatDateTime } from '../lib/format'

export default function ReviewSection({ targetType, targetId }: { targetType: 'EVENT' | 'TOUR'; targetId: number }) {
  const { user } = useAuth()
  const client = useQueryClient()
  const [rating, setRating] = useState(5)
  const [comment, setComment] = useState('')
  const [error, setError] = useState('')

  const reviews = useQuery({
    queryKey: ['reviews', targetType, targetId],
    queryFn: () => listReviews(targetType, targetId),
    enabled: !!targetId,
  })

  const send = useMutation({
    mutationFn: () => submitReview({ targetType, targetId, rating, comment }),
    onSuccess: () => {
      setComment('')
      setError('')
      client.invalidateQueries({ queryKey: ['reviews', targetType, targetId] })
    },
    onError: (err) => setError(getErrorMessage(err)),
  })

  return (
    <section className="mt-8 rounded-2xl border border-slate-200 bg-white p-6">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-lg font-semibold text-slate-900">Đánh giá từ khách hàng</h2>
        <span className="text-sm text-slate-600">
          ★ <strong>{reviews.data?.averageRating ?? 0}</strong>/5 ({reviews.data?.totalReviews ?? 0} đánh giá)
        </span>
      </div>

      {user?.role === 'CUSTOMER' && (
        <div className="mt-4 space-y-3 rounded-xl bg-slate-50 p-4">
          <div className="flex items-center gap-2 text-sm">
            <span className="text-slate-600">Chấm điểm:</span>
            {[1, 2, 3, 4, 5].map((star) => (
              <button
                key={star}
                type="button"
                onClick={() => setRating(star)}
                className={`text-lg ${star <= rating ? 'text-amber-500' : 'text-slate-300'}`}
              >
                ★
              </button>
            ))}
          </div>
          <textarea
            rows={2}
            value={comment}
            onChange={(e) => setComment(e.target.value)}
            placeholder="Chia sẻ trải nghiệm của bạn..."
            className="w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm"
          />
          {error && <p className="text-xs text-rose-600">{error}</p>}
          <button
            onClick={() => send.mutate()}
            disabled={send.isPending}
            className="rounded-lg bg-brand-600 px-4 py-2 text-xs font-semibold text-white disabled:opacity-60"
          >
            {send.isPending ? 'Đang gửi...' : 'Gửi đánh giá'}
          </button>
        </div>
      )}

      <div className="mt-4 space-y-3">
        {reviews.data?.items.length === 0 && <p className="text-sm text-slate-500">Chưa có đánh giá nào.</p>}
        {reviews.data?.items.map((item) => (
          <div key={item.id} className="border-t border-slate-100 pt-3 text-sm">
            <div className="flex items-center justify-between">
              <span className="font-medium text-slate-800">{item.userName}</span>
              <span className="text-xs text-slate-400">{formatDateTime(item.createdAt)}</span>
            </div>
            <p className="text-xs text-amber-500">{'★'.repeat(item.rating)}</p>
            {item.comment && <p className="mt-1 text-slate-600">{item.comment}</p>}
          </div>
        ))}
      </div>
    </section>
  )
}
