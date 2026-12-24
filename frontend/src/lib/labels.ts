// Vietnamese labels for the codes the API returns, so users never see raw values like "PENDING".

const pick = (table: Record<string, string>, value: string | null | undefined): string =>
  value ? (table[value.toUpperCase()] ?? value) : '—'

const ROLE: Record<string, string> = {
  CUSTOMER: 'Khách hàng',
  ORGANIZER: 'Nhà tổ chức',
  ADMIN: 'Quản trị viên',
}

const BOOKING_STATUS: Record<string, string> = {
  PENDING: 'Chờ thanh toán',
  CONFIRMED: 'Đã thanh toán',
  CANCELLED: 'Đã hủy',
  EXPIRED: 'Hết hạn giữ chỗ',
}

const CONTENT_STATUS: Record<string, string> = {
  PENDING: 'Chờ duyệt',
  PUBLISHED: 'Đang bán',
  REJECTED: 'Bị từ chối',
  HIDDEN: 'Đã gỡ',
  CANCELLED: 'Đã hủy',
}

const REQUEST_STATUS: Record<string, string> = {
  PENDING: 'Chờ duyệt',
  APPROVED: 'Đã duyệt',
  REJECTED: 'Bị từ chối',
}

const PAYMENT_STATUS: Record<string, string> = {
  PENDING: 'Đang xử lý',
  SUCCESS: 'Thành công',
  FAILED: 'Thất bại',
}

const ITEM_TYPE: Record<string, string> = {
  EVENT: 'Sự kiện',
  TOUR: 'Tour',
  POLICY: 'Chính sách',
  FAQ: 'Hỏi đáp',
}

const CATEGORY: Record<string, string> = {
  MUSIC: 'Âm nhạc',
  THEATER: 'Sân khấu',
  WORKSHOP: 'Workshop',
  SPORT: 'Thể thao',
}

const PAYMENT_METHOD: Record<string, string> = {
  MOCK: 'Ví TicketGo',
  VNPAY: 'VNPay',
  VNPAY_SANDBOX: 'VNPay',
}

export const roleLabel = (value?: string | null) => pick(ROLE, value)
export const bookingStatusLabel = (value?: string | null) => pick(BOOKING_STATUS, value)
export const contentStatusLabel = (value?: string | null) => pick(CONTENT_STATUS, value)
export const requestStatusLabel = (value?: string | null) => pick(REQUEST_STATUS, value)
export const paymentStatusLabel = (value?: string | null) => pick(PAYMENT_STATUS, value)
export const itemTypeLabel = (value?: string | null) => pick(ITEM_TYPE, value)
export const categoryLabel = (value?: string | null) => pick(CATEGORY, value)
export const paymentMethodLabel = (value?: string | null) => pick(PAYMENT_METHOD, value)

/** Tailwind classes for a status badge: green when done, amber when waiting, grey/red otherwise. */
export function statusTone(value?: string | null): string {
  switch ((value ?? '').toUpperCase()) {
    case 'CONFIRMED':
    case 'PUBLISHED':
    case 'SUCCESS':
    case 'APPROVED':
      return 'bg-emerald-50 text-emerald-700 ring-emerald-200'
    case 'PENDING':
      return 'bg-amber-50 text-amber-700 ring-amber-200'
    case 'REJECTED':
    case 'HIDDEN':
    case 'FAILED':
      return 'bg-rose-50 text-rose-700 ring-rose-200'
    default:
      return 'bg-slate-100 text-slate-600 ring-slate-200'
  }
}
