import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Empty, Notice, Panel, StatCard, Tabs, inputClass } from '../components/ui'
import { AllBookings, ContentModeration } from '../features/admin/AdminOperations'
import { OrganizerRequests, UserManagement } from '../features/admin/AdminPeople'
import {
  adminAiMetrics,
  adminContent,
  adminCreateVenue,
  adminCreateVoucher,
  adminDeleteVenue,
  adminDeleteVoucher,
  adminDislikedAnswers,
  adminOrganizerRequests,
  adminReindexAi,
  adminStats,
  adminToggleVoucher,
  adminVenues,
  adminVouchers,
  getErrorMessage,
} from '../lib/api'
import { formatCurrency, formatDateTime } from '../lib/format'

type Tab = 'overview' | 'requests' | 'content' | 'users' | 'bookings' | 'promotions' | 'ai'

export default function Admin() {
  const [tab, setTab] = useState<Tab>('overview')
  const stats = useQuery({ queryKey: ['admin-stats'], queryFn: adminStats })
  const pendingRequests = useQuery({ queryKey: ['admin-org-requests', 'PENDING'], queryFn: () => adminOrganizerRequests('PENDING') })
  const pendingContent = useQuery({ queryKey: ['admin-content', 'PENDING', '', ''], queryFn: () => adminContent({ status: 'PENDING' }) })
  const requestCount = pendingRequests.data?.length ?? 0
  const contentCount = pendingContent.data?.length ?? 0

  return (
    <div className="mx-auto max-w-6xl px-4 py-10">
      <h1 className="text-2xl font-bold text-slate-900">Quản trị hệ thống</h1>
      <p className="mt-1 text-sm text-slate-600">Duyệt nhà tổ chức và nội dung, quản lý tài khoản, đơn hàng, khuyến mãi và chất lượng trợ lý AI.</p>

      <div className="mt-6">
        <Tabs<Tab>
          active={tab}
          onChange={setTab}
          items={[
            { id: 'overview', label: 'Tổng quan' },
            { id: 'requests', label: 'Duyệt nhà tổ chức', badge: requestCount },
            { id: 'content', label: 'Kiểm duyệt nội dung', badge: contentCount },
            { id: 'users', label: 'Người dùng' },
            { id: 'bookings', label: 'Đơn hàng' },
            { id: 'promotions', label: 'Voucher & địa điểm' },
            { id: 'ai', label: 'Trợ lý AI' },
          ]}
        />
      </div>

      <div className="mt-6 space-y-6">
        {tab === 'overview' && (
          <>
            {stats.isError && <Notice kind="error">{getErrorMessage(stats.error)}</Notice>}
            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-5">
              <StatCard label="Người dùng" value={stats.data?.users} />
              <StatCard label="Sự kiện" value={stats.data?.events} />
              <StatCard label="Tour" value={stats.data?.tours} />
              <StatCard label="Đơn hàng" value={stats.data?.bookings} />
              <StatCard label="Doanh thu" value={stats.data && formatCurrency(stats.data.revenue)} />
            </div>
            <div className="grid gap-4 sm:grid-cols-2">
              <button onClick={() => setTab('requests')} className="rounded-2xl border border-slate-200 bg-white p-5 text-left hover:border-brand-300">
                <p className="text-3xl font-bold text-slate-900">{requestCount}</p>
                <p className="mt-1 text-sm text-slate-600">yêu cầu trở thành nhà tổ chức đang chờ duyệt →</p>
              </button>
              <button onClick={() => setTab('content')} className="rounded-2xl border border-slate-200 bg-white p-5 text-left hover:border-brand-300">
                <p className="text-3xl font-bold text-slate-900">{contentCount}</p>
                <p className="mt-1 text-sm text-slate-600">sự kiện/tour đang chờ kiểm duyệt →</p>
              </button>
            </div>
          </>
        )}
        {tab === 'requests' && <OrganizerRequests />}
        {tab === 'content' && <ContentModeration />}
        {tab === 'users' && <UserManagement />}
        {tab === 'bookings' && <AllBookings />}
        {tab === 'promotions' && <Promotions />}
        {tab === 'ai' && <AiQuality />}
      </div>
    </div>
  )
}

/**
 * How well the assistant answers. Admins see totals and the answers users marked 👎 (without who
 * asked), so they can fix the knowledge base, but cannot read anyone's conversations.
 */
function AiQuality() {
  const metrics = useQuery({ queryKey: ['admin-ai'], queryFn: adminAiMetrics })
  const disliked = useQuery({ queryKey: ['admin-ai-disliked'], queryFn: adminDislikedAnswers })
  const [notice, setNotice] = useState('')
  const [error, setError] = useState('')
  const reindex = useMutation({
    mutationFn: adminReindexAi,
    onSuccess: (res) => {
      setNotice(`Đã cập nhật ${res.chunks} đoạn dữ liệu cho trợ lý AI.`)
      setError('')
    },
    onError: (err) => setError(getErrorMessage(err)),
  })
  const m = metrics.data

  return (
    <>
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <StatCard tone="brand" label="Câu hỏi" value={m?.questions} />
        <StatCard tone="brand" label="Thời gian trả lời TB" value={m && `${m.avgLatencyMs} ms`} />
        <StatCard tone="brand" label="Trả lời bằng chế độ dự phòng" value={m && (m.answers ? `${Math.round((m.fallback / m.answers) * 100)}%` : '0%')} />
        <StatCard tone="brand" label="Đánh giá 👍 / 👎" value={m && `${m.positive} / ${m.negative}`} />
      </div>
      <Panel
        title="Dữ liệu tri thức"
        actions={
          <button
            onClick={() => reindex.mutate()}
            disabled={reindex.isPending}
            className="rounded-lg bg-brand-600 px-4 py-2 text-xs font-semibold text-white hover:bg-brand-700 disabled:opacity-60"
          >
            {reindex.isPending ? 'Đang cập nhật...' : 'Cập nhật lại toàn bộ dữ liệu'}
          </button>
        }
      >
        <p className="text-sm text-slate-600">
          Trợ lý tự cập nhật khi có sự kiện/tour được duyệt hoặc thay đổi. Chỉ cần bấm nút này khi sửa chính sách hoặc dữ liệu gốc.
        </p>
        <div className="mt-3 space-y-2">
          {notice && <Notice kind="success">{notice}</Notice>}
          {error && <Notice kind="error">{error}</Notice>}
        </div>
      </Panel>
      <Panel title="Câu trả lời bị đánh giá chưa đúng">
        <p className="mb-3 text-xs text-slate-500">Ẩn danh: không hiển thị người hỏi. Dùng để bổ sung chính sách hoặc mô tả sản phẩm còn thiếu.</p>
        {disliked.isError && <Notice kind="error">{getErrorMessage(disliked.error)}</Notice>}
        {disliked.data?.length === 0 && <Empty>Chưa có câu trả lời nào bị đánh giá 👎.</Empty>}
        <ul className="space-y-3">
          {disliked.data?.map((d) => (
            <li key={d.id} className="rounded-xl border border-slate-200 p-4 text-sm">
              <p className="font-medium text-slate-900">Hỏi: {d.question ?? '—'}</p>
              <p className="mt-2 line-clamp-4 whitespace-pre-line text-slate-600">Đáp: {d.answer}</p>
              {d.comment && <p className="mt-2 text-rose-700">Góp ý: {d.comment}</p>}
              <p className="mt-2 text-xs text-slate-400">
                {formatDateTime(d.createdAt)} · {d.provider}
                {d.fallback && ' · dự phòng'}
              </p>
            </li>
          ))}
        </ul>
      </Panel>
    </>
  )
}

function Promotions() {
  const client = useQueryClient()
  const [error, setError] = useState('')
  const [voucherForm, setVoucherForm] = useState({
    code: '',
    name: '',
    discountType: 'PERCENT' as 'PERCENT' | 'FIXED',
    discountValue: 10,
    minOrderAmount: 0,
  })
  const [venueForm, setVenueForm] = useState({ name: '', address: '', city: 'TP. Hồ Chí Minh', capacity: 500 })
  const vouchers = useQuery({ queryKey: ['admin-vouchers'], queryFn: adminVouchers })
  const venues = useQuery({ queryKey: ['admin-venues'], queryFn: adminVenues })
  const onError = (err: unknown) => setError(getErrorMessage(err))
  const reload = (key: string) => () => {
    setError('')
    client.invalidateQueries({ queryKey: [key] })
  }

  const createVoucher = useMutation({
    mutationFn: () => adminCreateVoucher(voucherForm),
    onSuccess: () => {
      setVoucherForm({ code: '', name: '', discountType: 'PERCENT', discountValue: 10, minOrderAmount: 0 })
      reload('admin-vouchers')()
    },
    onError,
  })
  const toggleVoucher = useMutation({ mutationFn: adminToggleVoucher, onSuccess: reload('admin-vouchers'), onError })
  const deleteVoucher = useMutation({ mutationFn: adminDeleteVoucher, onSuccess: reload('admin-vouchers'), onError })
  const createVenue = useMutation({
    mutationFn: () => adminCreateVenue(venueForm),
    onSuccess: () => {
      setVenueForm({ name: '', address: '', city: 'TP. Hồ Chí Minh', capacity: 500 })
      reload('admin-venues')()
    },
    onError,
  })
  const deleteVenue = useMutation({ mutationFn: adminDeleteVenue, onSuccess: reload('admin-venues'), onError })

  return (
    <>
      {error && <Notice kind="error">{error}</Notice>}
      <div className="grid gap-6 lg:grid-cols-2">
        <Panel title="Voucher">
          <form
            className="grid gap-2 sm:grid-cols-2"
            onSubmit={(e) => {
              e.preventDefault()
              createVoucher.mutate()
            }}
          >
            <input required placeholder="Mã (vd: SUMMER20)" value={voucherForm.code} onChange={(e) => setVoucherForm({ ...voucherForm, code: e.target.value })} className={inputClass} />
            <input placeholder="Tên ưu đãi" value={voucherForm.name} onChange={(e) => setVoucherForm({ ...voucherForm, name: e.target.value })} className={inputClass} />
            <select value={voucherForm.discountType} onChange={(e) => setVoucherForm({ ...voucherForm, discountType: e.target.value as 'PERCENT' | 'FIXED' })} className={inputClass}>
              <option value="PERCENT">Phần trăm (%)</option>
              <option value="FIXED">Số tiền cố định (VNĐ)</option>
            </select>
            <input type="number" min={1} value={voucherForm.discountValue} onChange={(e) => setVoucherForm({ ...voucherForm, discountValue: Number(e.target.value) })} className={inputClass} aria-label="Giá trị giảm" />
            <label className="text-xs text-slate-500 sm:col-span-2">
              Đơn tối thiểu (VNĐ)
              <input type="number" min={0} value={voucherForm.minOrderAmount} onChange={(e) => setVoucherForm({ ...voucherForm, minOrderAmount: Number(e.target.value) })} className={`${inputClass} mt-1`} />
            </label>
            <button disabled={createVoucher.isPending} className="rounded-lg bg-slate-900 px-3 py-2 text-sm font-semibold text-white sm:col-span-2">
              {createVoucher.isPending ? 'Đang tạo...' : 'Thêm voucher'}
            </button>
          </form>
          <ul className="mt-4 max-h-80 divide-y divide-slate-100 overflow-auto text-sm">
            {vouchers.data?.map((v) => (
              <li key={v.id} className="flex items-center justify-between py-2">
                <div>
                  <p className="font-medium text-slate-800">
                    {v.code} · {v.discountType === 'PERCENT' ? `${v.discountValue}%` : formatCurrency(v.discountValue)}
                    {!v.active && <span className="ml-2 text-xs text-slate-400">(đang tắt)</span>}
                  </p>
                  <p className="text-xs text-slate-500">
                    {v.name} · Đã dùng {v.usedCount}
                    {v.usageLimit ? `/${v.usageLimit}` : ''}
                  </p>
                </div>
                <div className="flex gap-2">
                  <button onClick={() => toggleVoucher.mutate(v.id)} className="rounded-lg border border-slate-300 px-2.5 py-1 text-xs">
                    {v.active ? 'Tắt' : 'Bật'}
                  </button>
                  <button
                    onClick={() => window.confirm(`Xoá voucher ${v.code}?`) && deleteVoucher.mutate(v.id)}
                    className="rounded-lg border border-rose-200 px-2.5 py-1 text-xs text-rose-600"
                  >
                    Xoá
                  </button>
                </div>
              </li>
            ))}
          </ul>
        </Panel>

        <Panel title="Địa điểm tổ chức">
          <form
            className="grid gap-2 sm:grid-cols-2"
            onSubmit={(e) => {
              e.preventDefault()
              createVenue.mutate()
            }}
          >
            <input required placeholder="Tên địa điểm" value={venueForm.name} onChange={(e) => setVenueForm({ ...venueForm, name: e.target.value })} className={inputClass} />
            <input placeholder="Thành phố" value={venueForm.city} onChange={(e) => setVenueForm({ ...venueForm, city: e.target.value })} className={inputClass} />
            <input placeholder="Địa chỉ" value={venueForm.address} onChange={(e) => setVenueForm({ ...venueForm, address: e.target.value })} className={`${inputClass} sm:col-span-2`} />
            <button disabled={createVenue.isPending} className="rounded-lg bg-slate-900 px-3 py-2 text-sm font-semibold text-white sm:col-span-2">
              {createVenue.isPending ? 'Đang thêm...' : 'Thêm địa điểm'}
            </button>
          </form>
          <p className="mt-3 text-xs text-slate-500">Nhà tổ chức chọn nhanh các địa điểm này khi tạo sự kiện.</p>
          <ul className="mt-2 max-h-80 divide-y divide-slate-100 overflow-auto text-sm">
            {venues.data?.length === 0 && <li className="py-2 text-slate-500">Chưa có địa điểm.</li>}
            {venues.data?.map((v) => (
              <li key={v.id} className="flex items-center justify-between py-2">
                <div>
                  <p className="font-medium text-slate-800">{v.name}</p>
                  <p className="text-xs text-slate-500">
                    {v.address} · {v.city}
                  </p>
                </div>
                <button
                  onClick={() => window.confirm(`Xoá địa điểm ${v.name}?`) && deleteVenue.mutate(v.id)}
                  className="rounded-lg border border-rose-200 px-2.5 py-1 text-xs text-rose-600"
                >
                  Xoá
                </button>
              </li>
            ))}
          </ul>
        </Panel>
      </div>
    </>
  )
}
