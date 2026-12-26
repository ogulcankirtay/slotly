import { browserTimeZone } from './format'

/** Common IANA zones for the picker; the browser's own zone is always included. */
const COMMON = [
  'Europe/Istanbul',
  'Europe/London',
  'Europe/Dublin',
  'Europe/Lisbon',
  'Europe/Paris',
  'Europe/Berlin',
  'Europe/Amsterdam',
  'Europe/Brussels',
  'Europe/Madrid',
  'Europe/Rome',
  'Europe/Vienna',
  'Europe/Zurich',
  'Europe/Stockholm',
  'Europe/Warsaw',
  'Europe/Athens',
  'Europe/Bucharest',
  'Europe/Kyiv',
  'Europe/Moscow',
  'Asia/Nicosia',
  'Asia/Baku',
  'Asia/Tbilisi',
  'Asia/Dubai',
  'Asia/Riyadh',
  'Asia/Tehran',
  'Asia/Karachi',
  'Asia/Kolkata',
  'Asia/Almaty',
  'Asia/Bangkok',
  'Asia/Singapore',
  'Asia/Shanghai',
  'Asia/Tokyo',
  'Asia/Seoul',
  'Australia/Sydney',
  'Pacific/Auckland',
  'Africa/Cairo',
  'Africa/Johannesburg',
  'Africa/Lagos',
  'America/New_York',
  'America/Chicago',
  'America/Denver',
  'America/Los_Angeles',
  'America/Toronto',
  'America/Mexico_City',
  'America/Sao_Paulo',
  'America/Buenos_Aires',
  'UTC',
]

export function timeZoneOptions(current?: string): string[] {
  const zones = new Set(COMMON)
  const browser = browserTimeZone()
  // the backend rejects fixed offsets and legacy ids without a slash
  if (browser.includes('/') || browser === 'UTC') zones.add(browser)
  if (current) zones.add(current)
  return [...zones].sort((a, b) => (a === 'UTC' ? 1 : b === 'UTC' ? -1 : a.localeCompare(b)))
}

export function defaultTimeZone(): string {
  const browser = browserTimeZone()
  return browser.includes('/') ? browser : 'Europe/Istanbul'
}
