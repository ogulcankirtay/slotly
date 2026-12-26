// Date/time helpers. Appointments are instants (ISO strings with Z); schedules and calendar
// days are business-local. Everything shown to a person is rendered in the business time
// zone with Intl.DateTimeFormat, never in the browser's zone.

import type { DayOfWeek } from '../api/types'

const LOCALE = 'en-GB'

const fmtCache = new Map<string, Intl.DateTimeFormat>()
function fmt(timeZone: string, options: Intl.DateTimeFormatOptions, locale = LOCALE): Intl.DateTimeFormat {
  const key = `${locale}|${timeZone}|${JSON.stringify(options)}`
  let f = fmtCache.get(key)
  if (!f) {
    f = new Intl.DateTimeFormat(locale, { ...options, timeZone })
    fmtCache.set(key, f)
  }
  return f
}

export function browserTimeZone(): string {
  try {
    return Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC'
  } catch {
    return 'UTC'
  }
}

/** "14:30" in the given zone. */
export function formatTime(iso: string, timeZone: string): string {
  return fmt(timeZone, { hour: '2-digit', minute: '2-digit', hourCycle: 'h23' }).format(new Date(iso))
}

/** "Sat, 26 Dec 2026" for an instant in the given zone. */
export function formatDate(iso: string, timeZone: string): string {
  return fmt(timeZone, { weekday: 'short', day: 'numeric', month: 'short', year: 'numeric' }).format(new Date(iso))
}

/** "Saturday, 26 December 2026" for an instant in the given zone. */
export function formatLongDate(iso: string, timeZone: string): string {
  return fmt(timeZone, { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' }).format(new Date(iso))
}

/** "Sat, 26 Dec 2026, 14:30" for an instant in the given zone. */
export function formatDateTime(iso: string | undefined, timeZone: string): string {
  if (!iso) return '-'
  return `${formatDate(iso, timeZone)}, ${formatTime(iso, timeZone)}`
}

export function formatTimeRange(startIso: string, endIso: string, timeZone: string): string {
  return `${formatTime(startIso, timeZone)} - ${formatTime(endIso, timeZone)}`
}

/** "GMT+3" style short offset label for a zone, plus its IANA id: "Europe/Istanbul (GMT+3)". */
export function timeZoneLabel(timeZone: string, at: Date = new Date()): string {
  try {
    const part = new Intl.DateTimeFormat('en-US', { timeZone, timeZoneName: 'shortOffset' })
      .formatToParts(at)
      .find((p) => p.type === 'timeZoneName')
    return part ? `${timeZone.replace(/_/g, ' ')} (${part.value})` : timeZone
  } catch {
    return timeZone
  }
}

// ---- local dates ("YYYY-MM-DD") --------------------------------------------

/** The calendar date of an instant in a zone, as "YYYY-MM-DD". */
export function localDateOf(instant: Date | string, timeZone: string): string {
  const d = typeof instant === 'string' ? new Date(instant) : instant
  return fmt(timeZone, { year: 'numeric', month: '2-digit', day: '2-digit' }, 'en-CA').format(d)
}

export function todayIn(timeZone: string): string {
  return localDateOf(new Date(), timeZone)
}

/** Minutes after local midnight of an instant in a zone (0..1439). */
export function localMinutes(iso: string, timeZone: string): number {
  const parts = fmt(timeZone, { hour: '2-digit', minute: '2-digit', hourCycle: 'h23' }, 'en-US').formatToParts(new Date(iso))
  const h = Number(parts.find((p) => p.type === 'hour')?.value ?? 0) % 24
  const m = Number(parts.find((p) => p.type === 'minute')?.value ?? 0)
  return h * 60 + m
}

function utcDate(day: string): Date {
  return new Date(`${day}T00:00:00Z`)
}

export function addDays(day: string, n: number): string {
  const d = utcDate(day)
  d.setUTCDate(d.getUTCDate() + n)
  return d.toISOString().slice(0, 10)
}

export function daysBetween(from: string, to: string): number {
  return Math.round((utcDate(to).getTime() - utcDate(from).getTime()) / 86_400_000)
}

const JS_DAY_TO_ENUM: DayOfWeek[] = ['SUNDAY', 'MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY']

export function dayOfWeek(day: string): DayOfWeek {
  return JS_DAY_TO_ENUM[utcDate(day).getUTCDay()]
}

/** Monday of the week containing the day. */
export function startOfWeek(day: string): string {
  const js = utcDate(day).getUTCDay()
  return addDays(day, js === 0 ? -6 : 1 - js)
}

/** A local date for display: "Sat, 26 Dec 2026". */
export function formatDay(day: string, options: Intl.DateTimeFormatOptions = {}): string {
  return fmt('UTC', { weekday: 'short', day: 'numeric', month: 'short', year: 'numeric', ...options }).format(utcDate(day))
}

export function formatDayParts(day: string): { weekday: string; day: string; month: string } {
  const d = utcDate(day)
  return {
    weekday: fmt('UTC', { weekday: 'short' }).format(d),
    day: fmt('UTC', { day: 'numeric' }).format(d),
    month: fmt('UTC', { month: 'short' }).format(d),
  }
}

export function dayLabel(dayOfWeek: DayOfWeek, short = false): string {
  const name = dayOfWeek.charAt(0) + dayOfWeek.slice(1).toLowerCase()
  return short ? name.slice(0, 3) : name
}

// ---- local "HH:mm" times ------------------------------------------------------

export function parseHm(hm: string): number {
  const [h, m] = hm.split(':').map(Number)
  return (h || 0) * 60 + (m || 0)
}

export function formatHm(minutes: number): string {
  const h = Math.floor(minutes / 60) % 24
  const m = minutes % 60
  return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}`
}

/**
 * The UTC instant of a local date + "HH:mm" in a zone. Uses the zone's offset at that
 * moment (two passes handle DST changes on that day).
 */
export function zonedInstant(day: string, hm: string, timeZone: string): Date {
  const [y, mo, d] = day.split('-').map(Number)
  const [h, mi] = hm.split(':').map(Number)
  const wall = Date.UTC(y, mo - 1, d, h, mi)
  let guess = wall - offsetMs(new Date(wall), timeZone)
  guess = wall - offsetMs(new Date(guess), timeZone)
  return new Date(guess)
}

function offsetMs(at: Date, timeZone: string): number {
  const parts = fmt(
    timeZone,
    { year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit', hourCycle: 'h23' },
    'en-US',
  ).formatToParts(at)
  const get = (t: string) => Number(parts.find((p) => p.type === t)?.value ?? 0)
  const asUtc = Date.UTC(get('year'), get('month') - 1, get('day'), get('hour') % 24, get('minute'), get('second'))
  return asUtc - Math.floor(at.getTime() / 1000) * 1000
}

// ---- money & numbers ----------------------------------------------------------

export function formatMoney(amount: number | undefined, currency: string | undefined): string {
  if (amount == null) return '-'
  const value = Number(amount)
  if (value === 0) return 'Free'
  try {
    return new Intl.NumberFormat('tr-TR', {
      style: 'currency',
      currency: currency || 'TRY',
      maximumFractionDigits: Number.isInteger(value) ? 0 : 2,
    }).format(value)
  } catch {
    return `${value.toFixed(2)} ${currency ?? ''}`.trim()
  }
}

export function formatMinutes(total: number): string {
  if (total < 60) return `${total} min`
  const h = Math.floor(total / 60)
  const m = total % 60
  return m ? `${h} h ${m} min` : `${h} h`
}

export function formatPercent(fraction: number | undefined, digits = 0): string {
  if (fraction == null || Number.isNaN(fraction)) return '-'
  return `${(fraction * 100).toFixed(digits)}%`
}

export function formatHour(hour: number): string {
  return `${String(hour).padStart(2, '0')}:00`
}

export function initials(name: string): string {
  return name
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((p) => p[0]!.toUpperCase())
    .join('')
}
