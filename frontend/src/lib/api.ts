import axios from 'axios'

export const TOKEN_KEY = 'tmdt_token'

export const api = axios.create({
  baseURL: '/api',
  timeout: 30_000,
  headers: { 'Content-Type': 'application/json' },
})

api.interceptors.request.use((config) => {
  const token = localStorage.getItem(TOKEN_KEY)
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

const sessionExpiredListeners = new Set<() => void>()

export function onSessionExpired(listener: () => void) {
  sessionExpiredListeners.add(listener)
  return () => {
    sessionExpiredListeners.delete(listener)
  }
}

// Some services also answer 401 for ownership errors, so only a 401 from
// GET /auth/me ends the session.
api.interceptors.response.use(undefined, (error: unknown) => {
  if (axios.isAxiosError(error) && error.response?.status === 401 && error.config) {
    const { url = '', method, headers } = error.config
    const token = localStorage.getItem(TOKEN_KEY)
    // Ignore requests sent without a token or with one that has since been replaced.
    const sentWithCurrentToken = token !== null && headers.Authorization === `Bearer ${token}`
    if (sentWithCurrentToken && url !== '/auth/login' && url !== '/auth/register') {
      if (method === 'get' && url === '/auth/me') {
        localStorage.removeItem(TOKEN_KEY)
        sessionExpiredListeners.forEach((listener) => listener())
      } else {
        // A 401 on this check comes back through this interceptor and ends the session.
        fetchMe().catch(() => undefined)
      }
    }
  }
  return Promise.reject(error)
})

export type ApiEnvelope<T> = {
  success: boolean
  message?: string
  data: T
}

export type User = {
  id: number
  email: string
  fullName: string
  phone?: string
  role: 'CUSTOMER' | 'ORGANIZER' | 'ADMIN'
}

export type AuthPayload = {
  accessToken: string
  tokenType: string
  expiresIn: number
  user: User
}

export type HealthPayload = { status: string; app: string; time: string }

export type EventCard = {
  id: number
  title: string
  slug: string
  category: string
  coverImageUrl?: string
  startAt: string
  venueName?: string
  city?: string
  minPrice: number
  /** Only on list cards: average stars and number of reviews. */
  averageRating?: number
  reviewCount?: number
}

export type TicketType = { id: number; name: string; price: number; remaining: number; maxPerOrder: number }

export type EventDetail = EventCard & {
  endAt: string
  description?: string
  address?: string
  tickets: TicketType[]
}

export type TourCard = {
  id: number
  title: string
  slug: string
  destination: string
  departureCity: string
  durationDays: number
  durationNights: number
  basePrice: number
  coverImageUrl?: string
  averageRating?: number
  reviewCount?: number
}

export type Schedule = {
  id: number
  departureDate: string
  returnDate: string
  price: number
  remaining: number
}

export type TourDetail = TourCard & {
  description?: string
  highlights: string[]
  included: string[]
  excluded: string[]
  schedules: Schedule[]
}

export type BookingSummary = {
  code: string
  bookingType: string
  status: string
  totalAmount: number
  createdAt: string
  expiresAt?: string
  itemCount: number
  itemsSummary?: string
  /** Event/tour page of the booking, and when it starts (for "Viết đánh giá"). */
  contentSlug?: string | null
  startsAt?: string | null
}

export type BookingItem = {
  id: number
  itemName: string
  quantity: number
  unitPrice: number
  amount: number
}

export type BookingDetail = BookingSummary & {
  subtotal: number
  discountAmount: number
  contactName: string
  contactEmail?: string
  contactPhone?: string
  confirmedAt?: string
  items: BookingItem[]
}

export type Ticket = {
  ticketId: number
  itemName: string
  quantity: number
  qrPngBase64: string
  checkedInAt?: string | null
}

export type Citation = { sourceType: string; sourceId?: number; title: string; url?: string; score: number }

export type ChatAnswer = {
  sessionId: number
  messageId: number
  answer: string
  citations: Citation[]
  provider: string
  latencyMs: number
  refused: boolean
  fallback: boolean
}

export type Recommendation = {
  type: 'EVENT' | 'TOUR'
  id: number
  title: string
  slug: string
  subtitle: string
  price: number
  coverImageUrl?: string
  reason: string
  url: string
  tags?: string[]
}

export type OrgStats = {
  revenue: number
  orders: number
  ticketsSold: number
  fillRate: number
  pendingEvents: number
  pendingTours: number
}

export type OrgBooking = {
  code: string
  bookingType: 'EVENT' | 'TOUR'
  status: string
  contactName: string
  contactEmail?: string
  contactPhone?: string
  totalAmount: number
  quantity: number
  createdAt: string
  confirmedAt?: string
  itemSummary: string
}

export type StaffTicket = { ticketId: number; itemName: string; quantity: number; checkedInAt?: string | null }

export type OrgBookingDetail = {
  booking: OrgBooking
  note?: string
  items: BookingItem[]
  tickets: StaffTicket[]
}

export type OrgEvent = {
  id: number
  title: string
  slug: string
  status: string
  category: string
  startAt: string
  sold: number
  quota: number
  reviewNote?: string
}

export type OrgTicketType = {
  id: number
  name: string
  price: number
  quota: number
  maxPerOrder: number
  sold: number
}

export type OrgEventDetail = {
  id: number
  title: string
  slug: string
  status: string
  reviewNote?: string
  category: string
  description?: string
  coverImageUrl?: string
  venueName?: string
  address?: string
  city?: string
  startAt: string
  endAt?: string
  tickets: OrgTicketType[]
}

export type OrgSchedule = {
  id: number
  departureDate: string
  returnDate?: string
  price: number
  seatsTotal: number
  sold: number
}

export type OrgTourDetail = {
  id: number
  title: string
  slug: string
  status: string
  reviewNote?: string
  destination: string
  departureCity: string
  durationDays: number
  durationNights: number
  basePrice: number
  description?: string
  coverImageUrl?: string
  highlights: string[]
  included: string[]
  excluded: string[]
  schedules: OrgSchedule[]
}

export type OrgTour = {
  id: number
  title: string
  slug: string
  status: string
  destination: string
  durationDays: number
  basePrice: number
  sold: number
  quota: number
  reviewNote?: string
}

export type Venue = { id: number; name: string; address: string; city: string; capacity?: number }

export type VoucherItem = {
  id: number
  code: string
  name: string
  discountType: string
  discountValue: number
  minOrderAmount: number
  maxDiscountAmount?: number
  usageLimit?: number
  usedCount: number
  active: boolean
}

export type ReviewSummary = {
  averageRating: number
  totalReviews: number
  items: { id: number; userName: string; rating: number; comment: string; createdAt: string }[]
}

export type ChatSession = { id: number; title: string; updatedAt: string; messages: number }

export type OrganizerRequest = {
  id: number
  userId: number
  userEmail?: string
  userName?: string
  organizationName: string
  phone: string
  description?: string
  status: 'PENDING' | 'APPROVED' | 'REJECTED'
  reviewNote?: string
  createdAt: string
  reviewedAt?: string
}

export type AdminUser = {
  id: number
  email: string
  fullName: string
  phone?: string
  role: User['role']
  enabled: boolean
  createdAt?: string
}

export type AdminContent = {
  id: number
  type: 'EVENT' | 'TOUR'
  title: string
  slug: string
  status: string
  reviewNote?: string
  organizerId: number
  place?: string
  startsAt?: string
  createdAt?: string
}

export type AdminBooking = {
  code: string
  userId: number
  bookingType: 'EVENT' | 'TOUR'
  status: string
  contactName: string
  contactEmail?: string
  contactPhone?: string
  subtotal: number
  discountAmount: number
  totalAmount: number
  createdAt: string
  confirmedAt?: string
  itemsSummary: string
}

export type AdminBookingDetail = {
  booking: AdminBooking
  note?: string
  items: BookingItem[]
  tickets: StaffTicket[]
}

export type DislikedAnswer = {
  id: number
  question?: string
  answer: string
  comment?: string
  provider?: string
  fallback: boolean
  createdAt: string
}

export type AdminStats = { users: number; events: number; tours: number; bookings: number; revenue: number }
export type AiMetrics = {
  questions: number
  answers: number
  fallback: number
  refused: number
  avgLatencyMs: number
  feedbackAvg: number
  positive: number
  negative: number
}

const unwrap = <T>(promise: Promise<{ data: ApiEnvelope<T> }>) => promise.then((res) => res.data.data)

export const getHealth = () => unwrap(api.get<ApiEnvelope<HealthPayload>>('/health'))

export const login = (email: string, password: string) =>
  unwrap(api.post<ApiEnvelope<AuthPayload>>('/auth/login', { email, password }))

export const register = (input: { email: string; password: string; fullName: string; phone?: string }) =>
  unwrap(api.post<ApiEnvelope<AuthPayload>>('/auth/register', input))

export const fetchMe = () => unwrap(api.get<ApiEnvelope<User>>('/auth/me'))
export const updateProfile = (input: { fullName: string; phone?: string }) =>
  unwrap(api.put<ApiEnvelope<User>>('/auth/me', input))
export const changePassword = (input: { currentPassword: string; newPassword: string }) =>
  unwrap(api.post<ApiEnvelope<string>>('/auth/change-password', input))
export const getMyOrganizerRequest = () =>
  unwrap(api.get<ApiEnvelope<OrganizerRequest | null>>('/auth/organizer-request'))
export const submitOrganizerRequest = (input: { organizationName: string; phone: string; description?: string }) =>
  unwrap(api.post<ApiEnvelope<OrganizerRequest>>('/auth/organizer-request', input))

export const listEvents = (q?: string, category?: string) =>
  unwrap(api.get<ApiEnvelope<EventCard[]>>('/public/events', { params: { q, category } }))

/** Events that already took place, newest first, with their ratings. */
export const listPastEvents = (limit = 8) =>
  unwrap(api.get<ApiEnvelope<EventCard[]>>('/public/events/past', { params: { limit } }))

export const getEvent = (slug: string) => unwrap(api.get<ApiEnvelope<EventDetail>>(`/public/events/${slug}`))

export const listTours = (q?: string, destination?: string) =>
  unwrap(api.get<ApiEnvelope<TourCard[]>>('/public/tours', { params: { q, destination } }))

export const getTour = (slug: string) => unwrap(api.get<ApiEnvelope<TourDetail>>(`/public/tours/${slug}`))

export const createBooking = (payload: {
  bookingType: 'EVENT' | 'TOUR'
  items: { refId: number; quantity: number }[]
  voucherCode?: string
  contactName?: string
  contactEmail?: string
  contactPhone?: string
  note?: string
}) => unwrap(api.post<ApiEnvelope<BookingSummary>>('/bookings', payload))

export const listBookings = () => unwrap(api.get<ApiEnvelope<BookingSummary[]>>('/bookings'))

export const getBooking = (code: string) => unwrap(api.get<ApiEnvelope<BookingDetail>>(`/bookings/${code}`))

export const cancelBooking = (code: string) => unwrap(api.post<ApiEnvelope<BookingSummary>>(`/bookings/${code}/cancel`))

export type PaymentMethodId = 'MOCK' | 'VNPAY'
export type PaymentMethodOption = { id: PaymentMethodId; label: string; available: boolean }
export type PaymentResult = {
  status: string
  txnRef: string
  amount: number
  paidAt?: string
  provider?: string
  redirectUrl?: string
}
export type VnpayReturnResult = {
  status: 'SUCCESS' | 'FAILED' | 'CANCELLED' | 'PAID_UNCONFIRMED' | 'INVALID'
  bookingCode?: string
  amount?: number
  message?: string
}

export const listPaymentMethods = () => unwrap(api.get<ApiEnvelope<PaymentMethodOption[]>>('/payments/methods'))

export const payBooking = (code: string, method: string = 'MOCK') =>
  unwrap(api.post<ApiEnvelope<PaymentResult>>(`/payments/${code}/pay`, null, { params: { method } }))

/** `search` is the raw location.search (with leading "?"), forwarded unchanged so the signature stays valid. */
export const verifyVnpayReturn = (search: string) =>
  unwrap(api.get<ApiEnvelope<VnpayReturnResult>>(`/payments/vnpay/return${search}`))

export const getTickets = (code: string) => unwrap(api.get<ApiEnvelope<Ticket[]>>(`/bookings/${code}/tickets`))

export const listReviews = (targetType: 'EVENT' | 'TOUR', targetId: number) =>
  unwrap(api.get<ApiEnvelope<ReviewSummary>>('/public/reviews', { params: { targetType, targetId } }))
export type ReviewEligibility = {
  canReview: boolean
  /** Why the form is closed: not bought yet, not attended yet, staff account... */
  reason?: string | null
  mine?: ReviewSummary['items'][number] | null
}

export const getReviewEligibility = (targetType: 'EVENT' | 'TOUR', targetId: number) =>
  unwrap(api.get<ApiEnvelope<ReviewEligibility>>('/reviews/eligibility', { params: { targetType, targetId } }))
export const submitReview = (input: { targetType: 'EVENT' | 'TOUR'; targetId: number; rating: number; comment: string }) =>
  unwrap(api.post<ApiEnvelope<unknown>>('/reviews', input))

export const listVenues = () => unwrap(api.get<ApiEnvelope<Venue[]>>('/public/venues'))

export const askAi = (message: string, sessionId?: number) =>
  unwrap(api.post<ApiEnvelope<ChatAnswer>>('/ai/chat', { message, sessionId }))

export const listChatSessions = () => unwrap(api.get<ApiEnvelope<ChatSession[]>>('/ai/chat/sessions'))
export const deleteChatSession = (sessionId: number) =>
  unwrap(api.delete<ApiEnvelope<string>>(`/ai/chat/${sessionId}`))
export const getChatMessages = (sessionId: number) =>
  unwrap(api.get<ApiEnvelope<{ id: number; role: string; content: string; createdAt: string }[]>>(`/ai/chat/${sessionId}/messages`))

export const sendFeedback = (messageId: number, rating: number, comment?: string) =>
  unwrap(api.post<ApiEnvelope<string>>('/ai/feedback', { messageId, rating, comment }))

export const getRecommendations = (limit = 4, interests: string[] = []) =>
  unwrap(
    api.get<ApiEnvelope<Recommendation[]>>('/ai/recommendations', {
      params: { limit, interests: interests.length ? interests.join(',') : undefined },
    }),
  )

export const saveInterests = (interests: string[]) =>
  unwrap(api.put<ApiEnvelope<string[]>>('/ai/interests', { interests }))

export const orgStats = () => unwrap(api.get<ApiEnvelope<OrgStats>>('/organizer/stats/overview'))
export const orgBookings = (params: { status?: string; q?: string } = {}) =>
  unwrap(api.get<ApiEnvelope<OrgBooking[]>>('/organizer/bookings', { params }))
export const orgBooking = (code: string) =>
  unwrap(api.get<ApiEnvelope<OrgBookingDetail>>(`/organizer/bookings/${code}`))
export const orgEvents = () => unwrap(api.get<ApiEnvelope<OrgEvent[]>>('/organizer/events'))
export const orgEvent = (id: number) => unwrap(api.get<ApiEnvelope<OrgEventDetail>>(`/organizer/events/${id}`))
export const orgTours = () => unwrap(api.get<ApiEnvelope<OrgTour[]>>('/organizer/tours'))
export const orgTour = (id: number) => unwrap(api.get<ApiEnvelope<OrgTourDetail>>(`/organizer/tours/${id}`))

export const createEvent = (payload: {
  title: string
  category: string
  description?: string
  startAt: string
  endAt?: string
  coverImageUrl?: string
  venueName?: string
  address?: string
  city?: string
  tickets: { name: string; price: number; quota: number; maxPerOrder: number }[]
}) => unwrap(api.post<ApiEnvelope<OrgEvent>>('/organizer/events', payload))

export type EventPayload = {
  title?: string
  category?: string
  description?: string
  startAt?: string
  endAt?: string
  coverImageUrl?: string
  venueName?: string
  address?: string
  city?: string
  tickets?: { name: string; price: number; quota: number; maxPerOrder: number }[]
}

export const updateEvent = (id: number, payload: EventPayload) => unwrap(api.put<ApiEnvelope<OrgEvent>>(`/organizer/events/${id}`, payload))

export const deleteEvent = (id: number) => unwrap(api.delete<ApiEnvelope<string>>(`/organizer/events/${id}`))

export const createTour = (payload: {
  title: string
  destination: string
  departureCity: string
  durationDays: number
  durationNights: number
  basePrice: number
  description?: string
  coverImageUrl?: string
  highlights?: string
  included?: string
  excluded?: string
  schedules: { departureDate: string; price: number; seatsTotal: number }[]
}) => unwrap(api.post<ApiEnvelope<{ id: number; title: string; status: string }>>('/organizer/tours', payload))

export type TourPayload = {
  title?: string
  destination?: string
  departureCity?: string
  durationDays?: number
  durationNights?: number
  basePrice?: number
  description?: string
  coverImageUrl?: string
  highlights?: string
  included?: string
  excluded?: string
  schedules?: { departureDate: string; returnDate?: string; price: number; seatsTotal: number }[]
}

export const updateTour = (id: number, payload: TourPayload) => unwrap(api.put<ApiEnvelope<OrgTour>>(`/organizer/tours/${id}`, payload))

export const deleteTour = (id: number) => unwrap(api.delete<ApiEnvelope<string>>(`/organizer/tours/${id}`))

export const aiDescribe = (payload: { destination: string; days: number; interests: string }) =>
  unwrap(api.post<ApiEnvelope<{ description: string }>>('/organizer/ai/describe', payload))

export const orgCheckin = (payload: { bookingCode?: string; ticketId?: number; qrPayload?: string }) =>
  unwrap(api.post<ApiEnvelope<string>>('/organizer/checkin', payload))

export const adminStats = () => unwrap(api.get<ApiEnvelope<AdminStats>>('/admin/stats/overview'))
export const adminUsers = (params: { q?: string; role?: string } = {}) =>
  unwrap(api.get<ApiEnvelope<AdminUser[]>>('/admin/users', { params }))
export const adminSetUserStatus = (id: number, enabled: boolean) =>
  unwrap(api.patch<ApiEnvelope<string>>(`/admin/users/${id}/status`, { enabled }))
export const adminSetUserRole = (id: number, role: 'CUSTOMER' | 'ORGANIZER') =>
  unwrap(api.patch<ApiEnvelope<AdminUser>>(`/admin/users/${id}/role`, { role }))
export const adminOrganizerRequests = (status?: string) =>
  unwrap(api.get<ApiEnvelope<OrganizerRequest[]>>('/admin/organizer-requests', { params: { status } }))
export const adminReviewOrganizerRequest = (id: number, approve: boolean, note?: string) =>
  unwrap(api.patch<ApiEnvelope<OrganizerRequest>>(`/admin/organizer-requests/${id}`, { approve, note }))
export const adminContent = (params: { type?: string; status?: string; q?: string } = {}) =>
  unwrap(api.get<ApiEnvelope<AdminContent[]>>('/admin/content', { params }))
export const adminSetContentStatus = (type: string, id: number, status: string, note?: string) =>
  unwrap(api.patch<ApiEnvelope<string>>(`/admin/content/${type}/${id}/status`, { status, note }))
export const adminBookings = (params: { status?: string; q?: string } = {}) =>
  unwrap(api.get<ApiEnvelope<AdminBooking[]>>('/admin/bookings', { params }))
export const adminBooking = (code: string) =>
  unwrap(api.get<ApiEnvelope<AdminBookingDetail>>(`/admin/bookings/${code}`))
export const adminAiMetrics = () => unwrap(api.get<ApiEnvelope<AiMetrics>>('/ai/metrics'))
export const adminDislikedAnswers = () => unwrap(api.get<ApiEnvelope<DislikedAnswer[]>>('/ai/metrics/disliked'))
export const adminReindexAi = () =>
  unwrap(api.post<ApiEnvelope<{ chunks: number; provider: string }>>('/ai/reindex'))
export const adminVouchers = () => unwrap(api.get<ApiEnvelope<VoucherItem[]>>('/admin/vouchers'))
export const adminCreateVoucher = (payload: {
  code: string
  name: string
  discountType: 'PERCENT' | 'FIXED'
  discountValue: number
  minOrderAmount?: number
  maxDiscountAmount?: number
  usageLimit?: number
  validDays?: number
}) => unwrap(api.post<ApiEnvelope<VoucherItem>>('/admin/vouchers', payload))
export const adminToggleVoucher = (id: number) =>
  unwrap(api.patch<ApiEnvelope<VoucherItem>>(`/admin/vouchers/${id}/toggle`))
export const adminDeleteVoucher = (id: number) =>
  unwrap(api.delete<ApiEnvelope<string>>(`/admin/vouchers/${id}`))
export const adminVenues = () => unwrap(api.get<ApiEnvelope<Venue[]>>('/admin/venues'))
export const adminCreateVenue = (payload: { name: string; address: string; city: string; capacity?: number }) =>
  unwrap(api.post<ApiEnvelope<Venue>>('/admin/venues', payload))
export const adminDeleteVenue = (id: number) =>
  unwrap(api.delete<ApiEnvelope<string>>(`/admin/venues/${id}`))

export function getErrorMessage(error: unknown): string {
  if (axios.isAxiosError(error)) {
    const payload = error.response?.data as { message?: string } | undefined
    if (payload?.message) return payload.message
    if (error.response?.status === 401) return 'Bạn cần đăng nhập để tiếp tục'
    if (error.response?.status === 403) return 'Tài khoản của bạn không có quyền thực hiện thao tác này'
    if (!error.response) return 'Không kết nối được tới máy chủ. Kiểm tra backend đã chạy chưa?'
  }
  return 'Đã có lỗi xảy ra, vui lòng thử lại'
}
