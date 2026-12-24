import { useMutation, useQuery } from '@tanstack/react-query'
import { useEffect, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { getBooking, getErrorMessage, listPaymentMethods, payBooking, type PaymentMethodId } from '../lib/api'
import { formatCurrency, formatDateTime } from '../lib/format'
import { bookingStatusLabel, paymentMethodLabel } from '../lib/labels'

function isHttpsUrl(url: string): boolean {
  try {
    return new URL(url).protocol === 'https:'
  } catch {
    return false
  }
}

export default function Pay() {
  const { code = '' } = useParams()
  const navigate = useNavigate()
  const [method, setMethod] = useState<PaymentMethodId>('MOCK')
  const [redirecting, setRedirecting] = useState(false)
  const booking = useQuery({ queryKey: ['booking', code], queryFn: () => getBooking(code), enabled: !!code })

  const methods = useQuery({ queryKey: ['payment-methods'], queryFn: listPaymentMethods })
  const vnpayAvailable = methods.data?.some((m) => m.id === 'VNPAY' && m.available) ?? false
  const activeMethod: PaymentMethodId = method === 'VNPAY' && !vnpayAvailable ? 'MOCK' : method

  // Coming back with the browser back button may restore this page from the back-forward cache.
  useEffect(() => {
    const onPageShow = (event: PageTransitionEvent) => {
      if (event.persisted) setRedirecting(false)
    }
    window.addEventListener('pageshow', onPageShow)
    return () => window.removeEventListener('pageshow', onPageShow)
  }, [])

  const pay = useMutation({
    mutationFn: () => payBooking(code, activeMethod),
    onSuccess: (result) => {
      if (activeMethod === 'VNPAY') {
        if (!result.redirectUrl) throw new Error('Không nhận được liên kết thanh toán VNPay. Vui lòng thử lại.')
        if (!isHttpsUrl(result.redirectUrl)) throw new Error('Liên kết thanh toán VNPay không hợp lệ. Vui lòng thử lại.')
        setRedirecting(true)
        window.location.assign(result.redirectUrl)
        return
      }
      navigate('/tickets')
    },
  })
  const busy = pay.isPending || redirecting

  if (booking.isLoading) return <p className="mx-auto max-w-3xl px-4 py-16 text-slate-500">Đang tải đơn...</p>
  if (booking.isError || !booking.data)
    return <p className="mx-auto max-w-3xl px-4 py-16 text-rose-600">{getErrorMessage(booking.error)}</p>

  const data = booking.data
  const paid = data.status === 'CONFIRMED'
  const closed = data.status === 'EXPIRED' || data.status === 'CANCELLED'

  return (
    <div className="mx-auto max-w-3xl px-4 py-10">
      <h1 className="text-2xl font-bold text-slate-900">Thanh toán đơn {data.code}</h1>
      <p className="mt-1 text-sm text-slate-600">
        Trạng thái: <strong>{bookingStatusLabel(data.status)}</strong>
        {data.status === 'PENDING' && data.expiresAt ? ` · giữ chỗ đến ${formatDateTime(data.expiresAt)}` : ''}
      </p>

      <div className="mt-6 rounded-2xl border border-slate-200 bg-white p-6">
        <h2 className="font-semibold text-slate-900">Chi tiết</h2>
        <ul className="mt-3 divide-y divide-slate-100">
          {data.items.map((item) => (
            <li key={item.id} className="flex items-center justify-between py-3 text-sm">
              <div>
                <p className="font-medium text-slate-800">{item.itemName}</p>
                <p className="text-slate-500">
                  {item.quantity} × {formatCurrency(item.unitPrice)}
                </p>
              </div>
              <p className="font-semibold text-slate-900">{formatCurrency(item.amount)}</p>
            </li>
          ))}
        </ul>

        <dl className="mt-4 space-y-2 border-t border-slate-100 pt-4 text-sm">
          <div className="flex justify-between">
            <dt className="text-slate-600">Tạm tính</dt>
            <dd>{formatCurrency(data.subtotal)}</dd>
          </div>
          <div className="flex justify-between">
            <dt className="text-slate-600">Giảm giá</dt>
            <dd className="text-emerald-600">−{formatCurrency(data.discountAmount)}</dd>
          </div>
          <div className="flex justify-between text-base font-bold">
            <dt>Tổng cộng</dt>
            <dd className="text-brand-700">{formatCurrency(data.totalAmount)}</dd>
          </div>
        </dl>

        {pay.isError && <p className="mt-4 text-sm text-rose-600">{getErrorMessage(pay.error)}</p>}

        {paid ? (
          <div className="mt-6 rounded-xl bg-emerald-50 p-4 text-sm text-emerald-800">
            Đơn đã thanh toán. Vé điện tử đã sẵn sàng.{' '}
            <Link to="/tickets" className="font-semibold underline">
              Xem vé của tôi
            </Link>
          </div>
        ) : closed ? (
          <div className="mt-6 rounded-xl bg-slate-100 p-4 text-sm text-slate-700">
            {data.status === 'EXPIRED'
              ? 'Đơn đã hết thời gian giữ chỗ nên không thể thanh toán. Bạn vui lòng đặt lại.'
              : 'Đơn đã được hủy.'}{' '}
            <Link to="/" className="font-semibold text-brand-700 underline">
              Về trang chủ
            </Link>
          </div>
        ) : (
          <div className="mt-6 space-y-4">
            <div className="grid gap-2 sm:grid-cols-2">
              {[
                { id: 'MOCK' as const, label: paymentMethodLabel('MOCK'), desc: 'Xác nhận tức thì, nhận vé ngay' },
                ...(vnpayAvailable
                  ? [{ id: 'VNPAY' as const, label: paymentMethodLabel('VNPAY'), desc: 'Thanh toán qua cổng VNPay (sandbox)' }]
                  : []),
              ].map((opt) => (
                <label
                  key={opt.id}
                  className={`cursor-pointer rounded-xl border p-3 text-sm ${
                    activeMethod === opt.id ? 'border-brand-500 bg-brand-50' : 'border-slate-200'
                  }`}
                >
                  <input
                    type="radio"
                    name="method"
                    checked={activeMethod === opt.id}
                    disabled={busy}
                    onChange={() => setMethod(opt.id)}
                    className="mr-2"
                  />
                  <strong>{opt.label}</strong>
                  <p className="ml-5 text-xs text-slate-500">{opt.desc}</p>
                </label>
              ))}
            </div>
            <button
              onClick={() => {
                if (!busy) pay.mutate()
              }}
              disabled={busy}
              className="w-full rounded-xl bg-brand-600 px-4 py-3 font-semibold text-white hover:bg-brand-700 disabled:opacity-60"
            >
              {redirecting
                ? 'Đang chuyển sang VNPay...'
                : pay.isPending
                  ? 'Đang xử lý...'
                  : `Thanh toán ${formatCurrency(data.totalAmount)} qua ${paymentMethodLabel(activeMethod)}`}
            </button>
          </div>
        )}
        {!paid && !closed && (
          <p className="mt-3 text-center text-xs text-slate-500">
            Bằng việc thanh toán, bạn đồng ý với chính sách hủy đơn của TicketGo.
          </p>
        )}
      </div>
    </div>
  )
}
