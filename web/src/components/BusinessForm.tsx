import { useState, type FormEvent } from 'react'
import { ApiError, errorMessage } from '../api/client'
import type { Business, BusinessRequest } from '../api/types'
import { timeZoneLabel } from '../lib/format'
import { defaultTimeZone, timeZoneOptions } from '../lib/timezones'
import { Alert, Button, Field, Input, Select } from './ui'

export function slugify(name: string): string {
  const map: Record<string, string> = { ç: 'c', ğ: 'g', ı: 'i', İ: 'i', ö: 'o', ş: 's', ü: 'u' }
  return name
    .toLowerCase()
    .replace(/[çğıİöşü]/g, (c) => map[c] ?? c)
    .normalize('NFKD')
    .replace(/[\u0300-\u036f]/g, '')
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '')
    .slice(0, 60)
    .replace(/-+$/g, '')
}

interface FormState {
  name: string
  slug: string
  timezone: string
  phone: string
  address: string
  slotStepMinutes: string
  minNoticeMinutes: string
  maxDaysAhead: string
  cancellationCutoffHours: string
}

function initial(b?: Business): FormState {
  return {
    name: b?.name ?? '',
    slug: b?.slug ?? '',
    timezone: b?.timezone ?? defaultTimeZone(),
    phone: b?.phone ?? '',
    address: b?.address ?? '',
    slotStepMinutes: String(b?.slotStepMinutes ?? 15),
    minNoticeMinutes: String(b?.minNoticeMinutes ?? 120),
    maxDaysAhead: String(b?.maxDaysAhead ?? 60),
    cancellationCutoffHours: String(b?.cancellationCutoffHours ?? 24),
  }
}

const STEP_OPTIONS = [5, 10, 15, 20, 30, 45, 60]
const NOTICE_OPTIONS = [
  { value: 0, label: 'No minimum' },
  { value: 30, label: '30 minutes' },
  { value: 60, label: '1 hour' },
  { value: 120, label: '2 hours' },
  { value: 240, label: '4 hours' },
  { value: 720, label: '12 hours' },
  { value: 1440, label: '1 day' },
  { value: 2880, label: '2 days' },
]

/** Business info and booking rules; used for onboarding (create) and settings (update). */
export function BusinessForm({
  business,
  submitLabel,
  onSubmit,
}: {
  business?: Business
  submitLabel: string
  onSubmit: (request: BusinessRequest) => Promise<void>
}) {
  const [form, setForm] = useState<FormState>(() => initial(business))
  const [slugTouched, setSlugTouched] = useState(!!business)
  const [error, setError] = useState<string | null>(null)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [busy, setBusy] = useState(false)

  const set = <K extends keyof FormState>(key: K, value: FormState[K]) => setForm((f) => ({ ...f, [key]: value }))

  const noticeOptions = NOTICE_OPTIONS.some((o) => String(o.value) === form.minNoticeMinutes)
    ? NOTICE_OPTIONS
    : [...NOTICE_OPTIONS, { value: Number(form.minNoticeMinutes), label: `${form.minNoticeMinutes} minutes` }]
  const stepOptions = STEP_OPTIONS.includes(Number(form.slotStepMinutes))
    ? STEP_OPTIONS
    : [...STEP_OPTIONS, Number(form.slotStepMinutes)].sort((a, b) => a - b)

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    setBusy(true)
    setError(null)
    setFieldErrors({})
    try {
      await onSubmit({
        name: form.name.trim(),
        slug: form.slug.trim(),
        timezone: form.timezone,
        phone: form.phone.trim() || undefined,
        address: form.address.trim() || undefined,
        slotStepMinutes: Number(form.slotStepMinutes),
        minNoticeMinutes: Number(form.minNoticeMinutes),
        maxDaysAhead: Number(form.maxDaysAhead),
        cancellationCutoffHours: Number(form.cancellationCutoffHours),
      })
    } catch (err) {
      setError(errorMessage(err))
      if (err instanceof ApiError) setFieldErrors(err.fieldErrors)
    } finally {
      setBusy(false)
    }
  }

  return (
    <form onSubmit={submit} className="space-y-6" noValidate>
      {error && <Alert>{error}</Alert>}

      <fieldset className="space-y-4">
        <legend className="text-sm font-semibold text-slate-900">Business</legend>
        <Field label="Name" htmlFor="b-name" error={fieldErrors.name}>
          <Input
            id="b-name"
            required
            maxLength={120}
            value={form.name}
            placeholder="Studio Bella"
            invalid={!!fieldErrors.name}
            onChange={(e) => {
              const name = e.target.value
              setForm((f) => ({ ...f, name, slug: slugTouched ? f.slug : slugify(name) }))
            }}
          />
        </Field>
        <Field
          label="Booking link"
          htmlFor="b-slug"
          error={fieldErrors.slug}
          hint="3-60 lowercase letters, digits or dashes. Changing it breaks links you have already shared."
        >
          <div className="flex rounded-md ring-1 ring-inset ring-slate-300 focus-within:ring-2 focus-within:ring-indigo-600">
            <span className="flex select-none items-center whitespace-nowrap pl-3 text-sm text-slate-500">
              {window.location.host}/book/
            </span>
            <input
              id="b-slug"
              required
              value={form.slug}
              onChange={(e) => {
                setSlugTouched(true)
                set('slug', e.target.value.toLowerCase().replace(/[^a-z0-9-]/g, ''))
              }}
              aria-invalid={!!fieldErrors.slug || undefined}
              className="block min-w-0 flex-1 border-0 bg-transparent py-2 pr-3 pl-0.5 text-sm text-slate-900 focus:outline-none"
              placeholder="studio-bella"
            />
          </div>
        </Field>
        <Field label="Time zone" htmlFor="b-tz" error={fieldErrors.timezone} hint="All times on the booking page are shown in this zone.">
          <Select id="b-tz" value={form.timezone} onChange={(e) => set('timezone', e.target.value)}>
            {timeZoneOptions(form.timezone).map((z) => (
              <option key={z} value={z}>
                {timeZoneLabel(z)}
              </option>
            ))}
          </Select>
        </Field>
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="Phone" htmlFor="b-phone" error={fieldErrors.phone}>
            <Input id="b-phone" type="tel" maxLength={40} value={form.phone} placeholder="+90 212 555 01 23" onChange={(e) => set('phone', e.target.value)} />
          </Field>
          <Field label="Address" htmlFor="b-address" error={fieldErrors.address}>
            <Input id="b-address" maxLength={300} value={form.address} onChange={(e) => set('address', e.target.value)} />
          </Field>
        </div>
      </fieldset>

      <fieldset className="space-y-4 border-t border-slate-200 pt-6">
        <legend className="text-sm font-semibold text-slate-900">Booking rules</legend>
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="Start times every" htmlFor="b-step" error={fieldErrors.slotStepMinutes} hint="Offer a start time every N minutes.">
            <Select id="b-step" value={form.slotStepMinutes} onChange={(e) => set('slotStepMinutes', e.target.value)}>
              {stepOptions.map((m) => (
                <option key={m} value={m}>
                  {m} minutes
                </option>
              ))}
            </Select>
          </Field>
          <Field label="Minimum notice" htmlFor="b-notice" error={fieldErrors.minNoticeMinutes} hint="How soon before the start customers can book online.">
            <Select id="b-notice" value={form.minNoticeMinutes} onChange={(e) => set('minNoticeMinutes', e.target.value)}>
              {noticeOptions.map((o) => (
                <option key={o.value} value={o.value}>
                  {o.label}
                </option>
              ))}
            </Select>
          </Field>
          <Field label="Book up to (days ahead)" htmlFor="b-ahead" error={fieldErrors.maxDaysAhead}>
            <Input id="b-ahead" type="number" min={1} max={365} value={form.maxDaysAhead} onChange={(e) => set('maxDaysAhead', e.target.value)} />
          </Field>
          <Field
            label="Cancellation cutoff (hours)"
            htmlFor="b-cutoff"
            error={fieldErrors.cancellationCutoffHours}
            hint="Customers can cancel or reschedule online until this many hours before."
          >
            <Input id="b-cutoff" type="number" min={0} max={720} value={form.cancellationCutoffHours} onChange={(e) => set('cancellationCutoffHours', e.target.value)} />
          </Field>
        </div>
      </fieldset>

      <div className="flex justify-end">
        <Button type="submit" variant="primary" loading={busy}>
          {submitLabel}
        </Button>
      </div>
    </form>
  )
}
