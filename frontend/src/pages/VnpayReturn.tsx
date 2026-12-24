import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect } from 'react'
import { Link, useLocation } from 'react-router-dom'
import { getErrorMessage, verifyVnpayReturn } from '../lib/api'
import { formatCurrency } from '../lib/format'

const box = 'mx-auto max-w-xl px-4 py-16'
const primaryBtn = 'inline-block rounded-xl bg-brand-600 px-4 py-2 font-semibold text-white hover:bg-brand-700'

export default function VnpayReturn() {
  const { search } = useLocation()
  const client = useQueryClient()
  const result = useQuery({
    queryKey: ['vnpay-return', search],
    queryFn: () => verifyVnpayReturn(search),
    enabled: search.length > 1,
    retry: false,
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
    staleTime: Infinity,
    gcTime: Infinity,
  })

  const data = result.data
  useEffect(() => {
    if (data?.status === 'SUCCESS') {
      if (data.bookingCode) client.invalidateQueries({ queryKey: ['booking', data.bookingCode] })
      client.invalidateQueries({ queryKey: ['bookings'] })
      client.invalidateQueries({ queryKey: ['tickets'] })
    }
  }, [data, client])

  if (search.length <= 1)
    return (
      <div className={box}>
        <Card tone="slate" title="Không xác minh được kết quả thanh toán">
          <Link to="/" className={primaryBtn}>Về trang chủ</Link>
        </Card>
      </div>
    )

  if (result.isLoading)
    return <p className={`${box} text-slate-500`}>Đang xác minh kết quả thanh toán...</p>

  if (result.isError || !data)
    return (
      <div className={box}>
        <Card tone="rose" title="Không kết nối được máy chủ">
          <p className="text-sm">{getErrorMessage(result.error)}</p>
          <p className="mt-2 text-sm">Nếu bạn đã bị trừ tiền, vui lòng kiểm tra mục “Vé của tôi” hoặc liên hệ hỗ trợ.</p>
          <div className="mt-4 flex gap-3">
            <button onClick={() => result.refetch()} className={primaryBtn}>Thử lại</button>
            <Link to="/tickets" className="px-4 py-2 font-semibold underline">Vé của tôi</Link>
          </div>
        </Card>
      </div>
    )

  const retry = data.bookingCode ? `/pay/${data.bookingCode}` : '/'
  const retryLabel = data.bookingCode ? 'Thử thanh toán lại' : 'Về trang chủ'

  return (
    <div className={box}>
      {data.status === 'SUCCESS' && (
        <Card tone="emerald" title="Thanh toán thành công">
          {data.bookingCode && <p className="text-sm">Mã đơn: <strong>{data.bookingCode}</strong></p>}
          {data.amount != null && <p className="text-sm">Số tiền: <strong>{formatCurrency(data.amount)}</strong></p>}
          <Link to="/tickets" className={`${primaryBtn} mt-4`}>Xem vé của tôi</Link>
        </Card>
      )}
      {data.status === 'CANCELLED' && (
        <Card tone="slate" title="Bạn đã huỷ thanh toán">
          <Link to={retry} className={`${primaryBtn} mt-4`}>{retryLabel}</Link>
        </Card>
      )}
      {data.status === 'FAILED' && (
        <Card tone="rose" title="Thanh toán không thành công">
          <p className="text-sm">{data.message ?? 'Giao dịch không thành công.'}</p>
          <Link to={retry} className={`${primaryBtn} mt-4`}>{retryLabel}</Link>
        </Card>
      )}
      {data.status === 'PAID_UNCONFIRMED' && (
        <Card tone="amber" title="Đã nhận thanh toán nhưng chưa xác nhận được đơn">
          <p className="text-sm">
            Chúng tôi đã nhận được tiền nhưng chưa thể xác nhận đơn hàng. Vui lòng liên hệ hỗ trợ
            {data.bookingCode ? <> và cung cấp mã đơn <strong>{data.bookingCode}</strong></> : null}.
          </p>
          <Link to="/tickets" className="mt-4 inline-block text-sm font-semibold underline">Vé của tôi</Link>
        </Card>
      )}
      {data.status === 'INVALID' && (
        <Card tone="slate" title="Không xác minh được kết quả thanh toán">
          <Link to="/" className={`${primaryBtn} mt-4`}>Về trang chủ</Link>
        </Card>
      )}
    </div>
  )
}

const TONES = {
  emerald: 'bg-emerald-50 text-emerald-800 border-emerald-200',
  rose: 'bg-rose-50 text-rose-800 border-rose-200',
  amber: 'bg-amber-50 text-amber-800 border-amber-200',
  slate: 'bg-slate-50 text-slate-800 border-slate-200',
}

function Card({ tone, title, children }: { tone: keyof typeof TONES; title: string; children: React.ReactNode }) {
  return (
    <div className={`rounded-2xl border p-6 ${TONES[tone]}`}>
      <h1 className="text-xl font-bold">{title}</h1>
      <div className="mt-3">{children}</div>
    </div>
  )
}
