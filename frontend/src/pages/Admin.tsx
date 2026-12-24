import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import {
  adminAiMetrics,
  adminCreateKnowledgeDoc,
  adminCreateVenue,
  adminCreateVoucher,
  adminDeleteKnowledgeDoc,
  adminDeleteVenue,
  adminDeleteVoucher,
  adminListKnowledgeDocs,
  adminPending,
  adminReindexAi,
  adminSetContentStatus,
  adminSetUserStatus,
  adminStats,
  adminToggleVoucher,
  adminUpdateKnowledgeDoc,
  adminUsers,
  adminVenues,
  adminVouchers,
  getErrorMessage,
} from '../lib/api'
import { formatCurrency, formatDateTime } from '../lib/format'

const emptyDocForm = { title: '', content: '', tags: '', active: true }

const parseTags = (raw: string) =>
  raw
    .split(',')
    .map((t) => t.trim())
    .filter(Boolean)

export default function Admin() {
  const client = useQueryClient()
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [voucherForm, setVoucherForm] = useState({
    code: '',
    name: '',
    discountType: 'PERCENT' as 'PERCENT' | 'FIXED',
    discountValue: 10,
    minOrderAmount: 0,
  })
  const [venueForm, setVenueForm] = useState({ name: '', address: '', city: 'TP. Hồ Chí Minh', capacity: 500 })
  const [docForm, setDocForm] = useState(emptyDocForm)
  const [editingDocId, setEditingDocId] = useState<number | null>(null)

  const stats = useQuery({ queryKey: ['admin-stats'], queryFn: adminStats })
  const metrics = useQuery({ queryKey: ['admin-ai'], queryFn: adminAiMetrics })
  const pending = useQuery({ queryKey: ['admin-pending'], queryFn: adminPending })
  const users = useQuery({ queryKey: ['admin-users'], queryFn: adminUsers })
  const vouchers = useQuery({ queryKey: ['admin-vouchers'], queryFn: adminVouchers })
  const venues = useQuery({ queryKey: ['admin-venues'], queryFn: adminVenues })
  const docs = useQuery({ queryKey: ['admin-knowledge-docs'], queryFn: adminListKnowledgeDocs })
  const failedLoads = [
    { label: 'thống kê', query: stats },
    { label: 'chỉ số AI', query: metrics },
    { label: 'nội dung chờ duyệt', query: pending },
    { label: 'người dùng', query: users },
    { label: 'voucher', query: vouchers },
    { label: 'địa điểm', query: venues },
    { label: 'kiến thức chatbot', query: docs },
  ].filter(({ query }) => query.isError)

  const reindex = useMutation({
    mutationFn: adminReindexAi,
    onSuccess: (res) => {
      setNotice(`Đã reindex ${res.chunks} chunks (provider: ${res.provider})`)
      setError('')
    },
    onError: (err) => setError(getErrorMessage(err)),
  })

  const createVoucher = useMutation({
    mutationFn: () => adminCreateVoucher(voucherForm),
    onSuccess: () => {
      setVoucherForm({ code: '', name: '', discountType: 'PERCENT', discountValue: 10, minOrderAmount: 0 })
      client.invalidateQueries({ queryKey: ['admin-vouchers'] })
    },
    onError: (err) => setError(getErrorMessage(err)),
  })

  const toggleVoucher = useMutation({
    mutationFn: adminToggleVoucher,
    onSuccess: () => client.invalidateQueries({ queryKey: ['admin-vouchers'] }),
    onError: (err) => setError(getErrorMessage(err)),
  })

  const deleteVoucher = useMutation({
    mutationFn: adminDeleteVoucher,
    onSuccess: () => client.invalidateQueries({ queryKey: ['admin-vouchers'] }),
    onError: (err) => setError(getErrorMessage(err)),
  })

  const createVenue = useMutation({
    mutationFn: () => adminCreateVenue(venueForm),
    onSuccess: () => {
      setVenueForm({ name: '', address: '', city: 'TP. Hồ Chí Minh', capacity: 500 })
      client.invalidateQueries({ queryKey: ['admin-venues'] })
    },
    onError: (err) => setError(getErrorMessage(err)),
  })

  const deleteVenue = useMutation({
    mutationFn: adminDeleteVenue,
    onSuccess: () => client.invalidateQueries({ queryKey: ['admin-venues'] }),
    onError: (err) => setError(getErrorMessage(err)),
  })

  const resetDocForm = () => {
    setDocForm(emptyDocForm)
    setEditingDocId(null)
  }

  const saveDoc = useMutation({
    mutationFn: () => {
      const payload = {
        title: docForm.title,
        content: docForm.content,
        tags: parseTags(docForm.tags),
        active: docForm.active,
      }
      return editingDocId === null
        ? adminCreateKnowledgeDoc(payload)
        : adminUpdateKnowledgeDoc(editingDocId, payload)
    },
    onSuccess: () => {
      resetDocForm()
      setError('')
      client.invalidateQueries({ queryKey: ['admin-knowledge-docs'] })
    },
    onError: (err) => setError(getErrorMessage(err)),
  })

  const deleteDoc = useMutation({
    mutationFn: adminDeleteKnowledgeDoc,
    onSuccess: (_data, id) => {
      if (id === editingDocId) resetDocForm()
      setError('')
      client.invalidateQueries({ queryKey: ['admin-knowledge-docs'] })
    },
    onError: (err) => setError(getErrorMessage(err)),
  })

  const review = useMutation({
    mutationFn: (input: { type: string; id: number; status: string }) =>
      adminSetContentStatus(input.type, input.id, input.status),
    onSuccess: () => {
      client.invalidateQueries({ queryKey: ['admin-pending'] })
      client.invalidateQueries({ queryKey: ['admin-stats'] })
    },
    onError: (err) => setError(getErrorMessage(err)),
  })

  const lock = useMutation({
    mutationFn: (input: { id: number; enabled: boolean }) =>
      adminSetUserStatus(input.id, input.enabled),
    onSuccess: () => client.invalidateQueries({ queryKey: ['admin-users'] }),
    onError: (err) => setError(getErrorMessage(err)),
  })

  return (
    <div className="mx-auto max-w-6xl px-4 py-10">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-bold text-slate-900">Quản trị hệ thống</h1>
        <button
          onClick={() => reindex.mutate()}
          disabled={reindex.isPending}
          className="rounded-lg bg-brand-600 px-4 py-2 text-xs font-semibold text-white hover:bg-brand-700 disabled:opacity-60"
        >
          {reindex.isPending ? 'Đang reindex...' : 'Reindex dữ liệu AI'}
        </button>
      </div>
      {notice && <p className="mt-3 rounded-lg bg-emerald-50 p-3 text-sm text-emerald-800">{notice}</p>}
      {error && <p className="mt-3 rounded-lg bg-rose-50 p-3 text-sm text-rose-700">{error}</p>}
      {failedLoads.length > 0 && (
        <p role="alert" className="mt-3 rounded-lg bg-rose-50 p-3 text-sm text-rose-700">
          Không tải được {failedLoads.map(({ label }) => label).join(', ')}: {getErrorMessage(failedLoads[0].query.error)}
        </p>
      )}

      <div className="mt-6 grid gap-4 sm:grid-cols-2 lg:grid-cols-5">
        {[
          { label: 'Người dùng', value: stats.data?.users },
          { label: 'Sự kiện', value: stats.data?.events },
          { label: 'Tour', value: stats.data?.tours },
          { label: 'Đơn hàng', value: stats.data?.bookings },
          { label: 'Doanh thu', value: stats.data && formatCurrency(stats.data.revenue) },
        ].map((card) => (
          <div key={card.label} className="rounded-2xl border border-slate-200 bg-white p-4">
            <p className="text-xs text-slate-500">{card.label}</p>
            <p className="mt-1 text-lg font-bold text-slate-900">{card.value ?? '—'}</p>
          </div>
        ))}
      </div>

      <div className="mt-6 grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        {[
          { label: 'Câu hỏi AI', value: metrics.data?.questions },
          { label: 'Thời gian TB', value: metrics.data && `${metrics.data.avgLatencyMs ?? 0} ms` },
          { label: 'Tỷ lệ dự phòng', value: metrics.data && (metrics.data.answers ? `${Math.round(((metrics.data.fallback) / metrics.data.answers) * 100)}%` : '0%') },
          { label: 'Đánh giá TB', value: metrics.data && (metrics.data.feedbackAvg ?? 0) },
        ].map((card) => (
          <div key={card.label} className="rounded-2xl border border-brand-100 bg-brand-50 p-4">
            <p className="text-xs text-brand-700">{card.label}</p>
            <p className="mt-1 text-lg font-bold text-brand-900">{card.value ?? '—'}</p>
          </div>
        ))}
      </div>

      <div className="mt-8 grid gap-6 lg:grid-cols-2">
        <section className="rounded-2xl border border-slate-200 bg-white p-5">
          <h2 className="font-semibold text-slate-900">Nội dung chờ duyệt</h2>
          <div className="mt-3 space-y-2 text-sm">
            {pending.data?.length === 0 && <p className="text-slate-500">Không có nội dung chờ duyệt.</p>}
            {pending.data?.map((item) => (
              <div key={`${item.type}-${item.id}`} className="flex items-center justify-between border-b border-slate-100 pb-2">
                <div>
                  <p className="font-medium text-slate-800">{item.title}</p>
                  <p className="text-xs text-slate-500">{item.type}</p>
                </div>
                <div className="flex gap-2">
                  <button
                    onClick={() => review.mutate({ type: item.type, id: item.id, status: 'PUBLISHED' })}
                    className="rounded-lg bg-emerald-600 px-3 py-1.5 text-xs font-semibold text-white"
                  >
                    Duyệt
                  </button>
                  <button
                    onClick={() => review.mutate({ type: item.type, id: item.id, status: 'REJECTED' })}
                    className="rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-semibold text-slate-700"
                  >
                    Từ chối
                  </button>
                </div>
              </div>
            ))}
          </div>
        </section>

        <section className="rounded-2xl border border-slate-200 bg-white p-5">
          <h2 className="font-semibold text-slate-900">Người dùng</h2>
          <div className="mt-3 max-h-72 space-y-2 overflow-auto text-sm">
            {users.data?.map((user) => (
              <div key={user.id} className="flex items-center justify-between border-b border-slate-100 pb-2">
                <div>
                  <p className="font-medium text-slate-800">{user.fullName}</p>
                  <p className="text-xs text-slate-500">
                    {user.email} · {user.role}
                  </p>
                </div>
                <div className="flex items-center gap-3">
                  <span className={`text-xs font-semibold ${user.enabled ? 'text-emerald-600' : 'text-rose-600'}`}>
                    {user.enabled ? 'Hoạt động' : 'Đã khoá'}
                  </span>
                  <button
                    disabled={lock.isPending}
                    onClick={() => lock.mutate({ id: user.id, enabled: !user.enabled })}
                    className="rounded-lg border border-slate-300 px-2.5 py-1 text-xs font-medium text-slate-700 disabled:opacity-50"
                  >
                    {user.enabled ? 'Khoá' : 'Mở khoá'}
                  </button>
                </div>
              </div>
            ))}
          </div>
        </section>
      </div>

      <div className="mt-8 grid gap-6 lg:grid-cols-2">
        <section className="rounded-2xl border border-slate-200 bg-white p-5">
          <h2 className="font-semibold text-slate-900">Quản lý Voucher</h2>
          <form
            className="mt-3 grid gap-2 sm:grid-cols-2"
            onSubmit={(e) => {
              e.preventDefault()
              createVoucher.mutate()
            }}
          >
            <input
              required
              placeholder="Mã (vd: SUMMER20)"
              value={voucherForm.code}
              onChange={(e) => setVoucherForm({ ...voucherForm, code: e.target.value })}
              className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm"
            />
            <input
              placeholder="Tên ưu đãi"
              value={voucherForm.name}
              onChange={(e) => setVoucherForm({ ...voucherForm, name: e.target.value })}
              className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm"
            />
            <select
              value={voucherForm.discountType}
              onChange={(e) =>
                setVoucherForm({ ...voucherForm, discountType: e.target.value as 'PERCENT' | 'FIXED' })
              }
              className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm"
            >
              <option value="PERCENT">Phần trăm (%)</option>
              <option value="FIXED">Số tiền cố định (VNĐ)</option>
            </select>
            <input
              type="number"
              min={1}
              value={voucherForm.discountValue}
              onChange={(e) => setVoucherForm({ ...voucherForm, discountValue: Number(e.target.value) })}
              className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm"
            />
            <button
              disabled={createVoucher.isPending}
              className="sm:col-span-2 rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-semibold text-white"
            >
              {createVoucher.isPending ? 'Đang tạo...' : 'Thêm voucher'}
            </button>
          </form>
          <div className="mt-4 max-h-60 space-y-2 overflow-auto text-sm">
            {vouchers.data?.map((v) => (
              <div key={v.id} className="flex items-center justify-between border-b border-slate-100 pb-2">
                <div>
                  <p className="font-medium text-slate-800">
                    {v.code} · {v.discountType === 'PERCENT' ? `${v.discountValue}%` : formatCurrency(v.discountValue)}
                  </p>
                  <p className="text-xs text-slate-500">
                    {v.name} · Đã dùng {v.usedCount}
                  </p>
                </div>
                <div className="flex gap-2">
                  <button
                    onClick={() => toggleVoucher.mutate(v.id)}
                    className="rounded-lg border border-slate-300 px-2.5 py-1 text-xs"
                  >
                    {v.active ? 'Tắt' : 'Bật'}
                  </button>
                  <button
                    onClick={() => deleteVoucher.mutate(v.id)}
                    className="rounded-lg border border-rose-200 px-2.5 py-1 text-xs text-rose-600"
                  >
                    Xóa
                  </button>
                </div>
              </div>
            ))}
          </div>
        </section>

        <section className="rounded-2xl border border-slate-200 bg-white p-5">
          <h2 className="font-semibold text-slate-900">Quản lý Địa điểm (Venues)</h2>
          <form
            className="mt-3 grid gap-2 sm:grid-cols-2"
            onSubmit={(e) => {
              e.preventDefault()
              createVenue.mutate()
            }}
          >
            <input
              required
              placeholder="Tên địa điểm"
              value={venueForm.name}
              onChange={(e) => setVenueForm({ ...venueForm, name: e.target.value })}
              className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm"
            />
            <input
              placeholder="Thành phố"
              value={venueForm.city}
              onChange={(e) => setVenueForm({ ...venueForm, city: e.target.value })}
              className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm"
            />
            <input
              placeholder="Địa chỉ"
              value={venueForm.address}
              onChange={(e) => setVenueForm({ ...venueForm, address: e.target.value })}
              className="sm:col-span-2 rounded-lg border border-slate-300 px-3 py-1.5 text-sm"
            />
            <button
              disabled={createVenue.isPending}
              className="sm:col-span-2 rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-semibold text-white"
            >
              {createVenue.isPending ? 'Đang thêm...' : 'Thêm địa điểm'}
            </button>
          </form>
          <div className="mt-4 max-h-60 space-y-2 overflow-auto text-sm">
            {venues.data?.length === 0 && <p className="text-slate-500">Chưa có địa điểm tùy chỉnh.</p>}
            {venues.data?.map((v) => (
              <div key={v.id} className="flex items-center justify-between border-b border-slate-100 pb-2">
                <div>
                  <p className="font-medium text-slate-800">{v.name}</p>
                  <p className="text-xs text-slate-500">
                    {v.address} · {v.city}
                  </p>
                </div>
                <button
                  onClick={() => deleteVenue.mutate(v.id)}
                  className="rounded-lg border border-rose-200 px-2.5 py-1 text-xs text-rose-600"
                >
                  Xóa
                </button>
              </div>
            ))}
          </div>
        </section>
      </div>

      <section className="mt-8 rounded-2xl border border-slate-200 bg-white p-5">
        <h2 className="font-semibold text-slate-900">Kiến thức chatbot</h2>
        <p className="mt-1 text-xs text-slate-500">
          Mọi thay đổi sẽ tự động được reindex ở chế độ nền, chatbot sẽ dùng nội dung mới sau ít phút.
        </p>
        <form
          className="mt-3 grid gap-2"
          onSubmit={(e) => {
            e.preventDefault()
            saveDoc.mutate()
          }}
        >
          <input
            required
            maxLength={300}
            placeholder="Tiêu đề"
            value={docForm.title}
            onChange={(e) => setDocForm({ ...docForm, title: e.target.value })}
            className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm"
          />
          <textarea
            required
            rows={6}
            maxLength={20000}
            placeholder="Nội dung (chính sách, FAQ...)"
            value={docForm.content}
            onChange={(e) => setDocForm({ ...docForm, content: e.target.value })}
            className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm"
          />
          <input
            placeholder="Từ khóa, cách nhau bằng dấu phẩy (tối đa 10)"
            value={docForm.tags}
            onChange={(e) => setDocForm({ ...docForm, tags: e.target.value })}
            className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm"
          />
          <label className="flex items-center gap-2 text-sm text-slate-700">
            <input
              type="checkbox"
              checked={docForm.active}
              onChange={(e) => setDocForm({ ...docForm, active: e.target.checked })}
            />
            Đang áp dụng
          </label>
          <div className="flex gap-2">
            <button
              disabled={saveDoc.isPending}
              className="rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-semibold text-white disabled:opacity-60"
            >
              {saveDoc.isPending ? 'Đang lưu...' : editingDocId === null ? 'Thêm tài liệu' : 'Cập nhật tài liệu'}
            </button>
            {editingDocId !== null && (
              <button
                type="button"
                onClick={resetDocForm}
                className="rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-medium text-slate-700"
              >
                Hủy sửa
              </button>
            )}
          </div>
        </form>
        <div className="mt-4 max-h-80 space-y-2 overflow-auto text-sm">
          {docs.data?.length === 0 && <p className="text-slate-500">Chưa có tài liệu nào.</p>}
          {docs.data?.map((d) => (
            <div key={d.id} className="flex items-center justify-between gap-3 border-b border-slate-100 pb-2">
              <div className="min-w-0">
                <p className="truncate font-medium text-slate-800">{d.title}</p>
                <p className="text-xs text-slate-500">
                  {d.tags.length > 0 ? d.tags.join(', ') : 'Không có từ khóa'} · Cập nhật {formatDateTime(d.updatedAt)}
                </p>
              </div>
              <div className="flex shrink-0 items-center gap-2">
                <span className={`text-xs font-semibold ${d.active ? 'text-emerald-600' : 'text-slate-400'}`}>
                  {d.active ? 'Đang áp dụng' : 'Đã tắt'}
                </span>
                <button
                  onClick={() => {
                    setEditingDocId(d.id)
                    setDocForm({ title: d.title, content: d.content, tags: d.tags.join(', '), active: d.active })
                  }}
                  className="rounded-lg border border-slate-300 px-2.5 py-1 text-xs"
                >
                  Sửa
                </button>
                <button
                  disabled={deleteDoc.isPending}
                  onClick={() => {
                    if (window.confirm(`Xóa tài liệu "${d.title}"?`)) deleteDoc.mutate(d.id)
                  }}
                  className="rounded-lg border border-rose-200 px-2.5 py-1 text-xs text-rose-600 disabled:opacity-50"
                >
                  Xóa
                </button>
              </div>
            </div>
          ))}
        </div>
      </section>
    </div>
  )
}
