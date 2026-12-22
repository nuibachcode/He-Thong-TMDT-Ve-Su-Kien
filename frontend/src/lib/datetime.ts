// Date helpers for forms: the platform runs on Vietnam time whatever the browser's time zone.

const ZONE = 'Asia/Ho_Chi_Minh'

/** ISO instant -> value for <input type="datetime-local"> in Vietnam time ("2026-12-31T19:30"). */
export function toLocalInput(iso?: string | null): string {
  if (!iso) return ''
  const parts = Object.fromEntries(
    new Intl.DateTimeFormat('en-CA', {
      timeZone: ZONE,
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
      hour: '2-digit',
      minute: '2-digit',
      hourCycle: 'h23',
    })
      .formatToParts(new Date(iso))
      .map((p) => [p.type, p.value]),
  )
  return `${parts.year}-${parts.month}-${parts.day}T${parts.hour}:${parts.minute}`
}

/** Today in Vietnam as YYYY-MM-DD, for min= on date inputs. */
export function todayInVietnam(): string {
  return new Intl.DateTimeFormat('en-CA', { timeZone: ZONE }).format(new Date())
}

export function formatDate(value?: string | null): string {
  if (!value) return '—'
  const date = /^\d{4}-\d{2}-\d{2}$/.test(value) ? new Date(`${value}T00:00:00+07:00`) : new Date(value)
  return new Intl.DateTimeFormat('vi-VN', { dateStyle: 'medium', timeZone: ZONE }).format(date)
}
