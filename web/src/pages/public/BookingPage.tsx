import { useEffect, useRef, useState, type Dispatch, type FormEvent, type SetStateAction } from 'react'
import { Link, useParams } from 'react-router'
import { ApiError, errorMessage } from '../../api/client'
import { publicApi } from '../../api/endpoints'
import type { BookingResponse, PublicBusiness, PublicService, SlotView } from '../../api/types'
import { CopyButton } from '../../components/CopyButton'
import { DateStrip } from '../../components/DateStrip'
import { SlotGrid } from '../../components/SlotGrid'
import { Alert, Field, Icon, icons, Input, Loading, Textarea } from '../../components/ui'
import { browserTimeZone, formatLongDate, initials, formatMinutes, formatMoney, formatTimeRange, timeZoneLabel, todayIn } from '../../lib/format'
import { useAsync, useDocumentTitle } from '../../lib/hooks'
import { downloadIcs, googleCalendarUrl, type IcsEvent } from '../../lib/ics'
import { uuid } from '../../lib/ids'
import { BigButton, BusinessHeader, PublicCard, PublicError, PublicShell } from './PublicShell'

type Step = 'service' | 'staff' | 'time' | 'details' | 'done'
const STEPS: { key: Exclude<Step, 'done'>; label: string }[] = [
  { key: 'service', label: 'Service' },
  { key: 'staff', label: 'Staff' },
  { key: 'time', label: 'Time' },
  { key: 'details', label: 'Details' },
]

const ANYONE = 0

interface CustomerForm {
  name: string
  phone: string
  email: string
  note: string
}
const PHONE_RE = /^\+?[0-9 ()-]{6,40}$/

export function BookingPage() {
  const { slug = '' } = useParams()
  const biz = useAsync(() => publicApi.business(slug), [slug])
  useDocumentTitle(biz.data ? `Book at ${biz.data.name}` : 'Book an appointment')

  if (biz.loading && !biz.data) {
    return (
      <PublicShell>
        <Loading />
      </PublicShell>
    )
  }
  if (!biz.data) {
    const notFound = biz.error && /not found/i.test(biz.error)
    return (
      <PublicError title={notFound ? 'Booking page not found' : 'Could not load the booking page'}>
        {notFound ? 'Check the link you were given, or contact the business directly.' : biz.error}
      </PublicError>
    )
  }
  return <Wizard business={biz.data} />
}

function Wizard({ business }: { business: PublicBusiness }) {
  const tz = business.timezone
  const today = todayIn(tz)
  const [step, setStep] = useState<Step>('service')
  const [service, setService] = useState<PublicService | null>(null)
  const [staffId, setStaffId] = useState<number>(ANYONE)
  const [date, setDate] = useState(today)
  const [slot, setSlot] = useState<SlotView | null>(null)
  const [conflict, setConflict] = useState(false)
  const [booking, setBooking] = useState<BookingResponse | null>(null)
  // kept here so the details survive going back to pick another time
  const [customer, setCustomer] = useState<CustomerForm>({ name: '', phone: '', email: '', note: '' })
  const top = useRef<HTMLDivElement>(null)

  const staffForService = service ? business.staff.filter((s) => service.staffIds.includes(s.id)) : []
  const staffName = (id: number) => business.staff.find((s) => s.id === id)?.name

  const go = (next: Step) => {
    setStep(next)
    top.current?.scrollIntoView({ behavior: 'smooth', block: 'start' })
  }

  const slots = useAsync(
    async () => (service && step === 'time' ? publicApi.availability(business.slug, service.id, date, staffId || undefined) : undefined),
    [business.slug, service?.id, staffId, date, step],
  )

  if (step === 'done' && booking) return <Success business={business} booking={booking} />

  const stepIndex = STEPS.findIndex((s) => s.key === step)

  return (
    <PublicShell>
      <div ref={top} className="scroll-mt-4" />
      <BusinessHeader name={business.name} address={business.address} phone={business.phone} />

      <ol className="mb-5 flex items-center gap-2" aria-label="Booking steps">
        {STEPS.map((s, i) => (
          <li key={s.key} className="flex flex-1 flex-col gap-1.5">
            <span className={`h-1.5 rounded-full ${i <= stepIndex ? 'bg-indigo-600' : 'bg-slate-200'}`} />
            <span
              className={`text-xs font-medium ${i === stepIndex ? 'text-indigo-700' : i < stepIndex ? 'text-slate-600' : 'text-slate-400'}`}
              aria-current={i === stepIndex ? 'step' : undefined}
            >
              {s.label}
            </span>
          </li>
        ))}
      </ol>

      {stepIndex > 0 && service && (
        <Summary
          business={business}
          service={service}
          staffName={step !== 'staff' ? (staffId ? staffName(staffId) : 'Anyone available') : undefined}
          slot={step === 'details' ? slot : null}
          onEdit={(s) => go(s)}
        />
      )}

      {step === 'service' && (
        <section aria-labelledby="h-service">
          <h2 id="h-service" className="mb-3 text-lg font-semibold text-slate-900">
            Choose a service
          </h2>
          {business.services.length === 0 ? (
            <PublicCard>
              <p className="text-center text-sm text-slate-500">Online booking is not available yet. Please contact the business.</p>
            </PublicCard>
          ) : (
            <div className="space-y-3">
              {business.services.map((sv) => (
                <button
                  key={sv.id}
                  type="button"
                  onClick={() => {
                    setService(sv)
                    setSlot(null)
                    const forService = business.staff.filter((s) => sv.staffIds.includes(s.id))
                    if (forService.length === 1) {
                      setStaffId(forService[0].id)
                      go('time')
                    } else {
                      if (staffId && !sv.staffIds.includes(staffId)) setStaffId(ANYONE)
                      go('staff')
                    }
                  }}
                  className={`group flex w-full items-center gap-4 rounded-2xl border bg-white p-4 text-left shadow-sm transition hover:border-indigo-400 hover:shadow-md sm:p-5 ${
                    service?.id === sv.id ? 'border-indigo-500 ring-2 ring-indigo-500/20' : 'border-slate-200'
                  }`}
                >
                  <div className="min-w-0 flex-1">
                    <p className="text-base font-semibold text-slate-900">{sv.name}</p>
                    {sv.description && <p className="mt-0.5 line-clamp-2 text-sm text-slate-500">{sv.description}</p>}
                    <p className="mt-2 inline-flex items-center gap-1.5 text-sm text-slate-600">
                      <Icon d={icons.clock} className="h-4 w-4 text-slate-400" />
                      {formatMinutes(sv.durationMinutes)}
                    </p>
                  </div>
                  <div className="flex shrink-0 items-center gap-3">
                    <span className="text-base font-semibold tabular-nums text-slate-900">{formatMoney(sv.price, sv.currency)}</span>
                    <Icon d={icons.chevronRight} className="h-5 w-5 text-slate-300 group-hover:text-indigo-500" />
                  </div>
                </button>
              ))}
            </div>
          )}
        </section>
      )}

      {step === 'staff' && service && (
        <section aria-labelledby="h-staff">
          <h2 id="h-staff" className="mb-3 text-lg font-semibold text-slate-900">
            Who would you like?
          </h2>
          <div className="grid gap-3 sm:grid-cols-2">
            {[{ id: ANYONE, name: 'Anyone available' }, ...staffForService].map((s) => (
              <button
                key={s.id}
                type="button"
                onClick={() => {
                  setStaffId(s.id)
                  setSlot(null)
                  go('time')
                }}
                className={`flex min-h-16 items-center gap-3 rounded-2xl border bg-white p-4 text-left shadow-sm transition hover:border-indigo-400 hover:shadow-md ${
                  staffId === s.id ? 'border-indigo-500 ring-2 ring-indigo-500/20' : 'border-slate-200'
                }`}
              >
                <span
                  className={`flex h-11 w-11 shrink-0 items-center justify-center rounded-full text-sm font-semibold ${
                    s.id === ANYONE ? 'bg-indigo-600 text-white' : 'bg-indigo-100 text-indigo-700'
                  }`}
                >
                  {s.id === ANYONE ? <Icon d={icons.user} className="h-5 w-5" /> : initials(s.name ?? '?')}
                </span>
                <span>
                  <span className="block font-semibold text-slate-900">{s.name}</span>
                  {s.id === ANYONE && <span className="block text-sm text-slate-500">Most availability</span>}
                </span>
              </button>
            ))}
          </div>
          <BackLink onClick={() => go('service')} />
        </section>
      )}

      {step === 'time' && service && (
        <section aria-labelledby="h-time">
          <div className="mb-3 flex flex-wrap items-baseline justify-between gap-x-3">
            <h2 id="h-time" className="text-lg font-semibold text-slate-900">
              Pick a date and time
            </h2>
            <TzNote tz={tz} />
          </div>
          {conflict && (
            <div className="mb-3">
              <Alert tone="warning">That time was just taken by someone else. Here are the times still free.</Alert>
            </div>
          )}
          <PublicCard className="space-y-5">
            <DateStrip
              start={today}
              count={business.rules.maxDaysAhead + 1}
              value={date}
              today={today}
              onChange={(d) => {
                setDate(d)
                setSlot(null)
              }}
            />
            <div>
              <p className="mb-3 text-sm font-medium text-slate-700">{formatLongDate(`${date}T12:00:00Z`, 'UTC')}</p>
              <SlotGrid
                slots={slots.data}
                loading={slots.loading}
                error={slots.error}
                selected={slot?.startsAt ?? null}
                onSelect={(s) => {
                  setSlot(s)
                  setConflict(false)
                  go('details')
                }}
              />
            </div>
          </PublicCard>
          <BackLink onClick={() => go(staffForService.length === 1 ? 'service' : 'staff')} />
        </section>
      )}

      {step === 'details' && service && slot && (
        <DetailsStep
          business={business}
          service={service}
          staffId={staffId || undefined}
          slot={slot}
          customer={customer}
          setCustomer={setCustomer}
          onBack={() => go('time')}
          onConflict={() => {
            setConflict(true)
            setSlot(null)
            go('time')
            void slots.reload()
          }}
          onBooked={(b) => {
            setBooking(b)
            go('done')
          }}
        />
      )}
    </PublicShell>
  )
}

function TzNote({ tz }: { tz: string }) {
  const differs = browserTimeZone() !== tz
  return (
    <p className={`text-xs ${differs ? 'font-medium text-amber-700' : 'text-slate-500'}`}>
      Times in {timeZoneLabel(tz)}
      {differs && ' (not your device time zone)'}
    </p>
  )
}

function BackLink({ onClick }: { onClick: () => void }) {
  return (
    <button type="button" onClick={onClick} className="mt-5 inline-flex min-h-11 items-center gap-1 text-sm font-medium text-slate-600 hover:text-slate-900">
      <Icon d={icons.chevronLeft} className="h-4 w-4" /> Back
    </button>
  )
}

function Summary({
  business,
  service,
  staffName,
  slot,
  onEdit,
}: {
  business: PublicBusiness
  service: PublicService
  staffName?: string
  slot: SlotView | null
  onEdit: (step: Step) => void
}) {
  const tz = business.timezone
  const rows: { label: string; value: string; step: Step }[] = [
    { label: 'Service', value: `${service.name}, ${formatMinutes(service.durationMinutes)}`, step: 'service' },
  ]
  if (staffName) rows.push({ label: 'With', value: staffName, step: 'staff' })
  if (slot) rows.push({ label: 'When', value: `${formatLongDate(slot.startsAt, tz)}, ${formatTimeRange(slot.startsAt, slot.endsAt, tz)}`, step: 'time' })
  return (
    <dl className="mb-5 divide-y divide-slate-100 rounded-2xl bg-white/80 px-4 text-sm ring-1 ring-slate-200">
      {rows.map((r) => (
        <div key={r.label} className="flex items-center gap-3 py-2.5">
          <dt className="w-16 shrink-0 text-slate-500">{r.label}</dt>
          <dd className="min-w-0 flex-1 font-medium text-slate-900">{r.value}</dd>
          <button type="button" onClick={() => onEdit(r.step)} className="min-h-9 shrink-0 px-1 text-sm font-medium text-indigo-700 hover:text-indigo-900">
            Change
          </button>
        </div>
      ))}
    </dl>
  )
}

function DetailsStep({
  business,
  service,
  staffId,
  slot,
  customer,
  setCustomer,
  onBack,
  onConflict,
  onBooked,
}: {
  business: PublicBusiness
  service: PublicService
  staffId?: number
  slot: SlotView
  customer: CustomerForm
  setCustomer: Dispatch<SetStateAction<CustomerForm>>
  onBack: () => void
  onConflict: () => void
  onBooked: (b: BookingResponse) => void
}) {
  const { name, phone, email, note } = customer
  const setName = (v: string) => setCustomer((c) => ({ ...c, name: v }))
  const setPhone = (v: string) => setCustomer((c) => ({ ...c, phone: v }))
  const setEmail = (v: string) => setCustomer((c) => ({ ...c, email: v }))
  const setNote = (v: string) => setCustomer((c) => ({ ...c, note: v }))
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  // One key per confirmation attempt: reused when the same booking is retried after a
  // network error or timeout, so the server never books twice.
  const attempt = useRef<{ key: string; body: string } | null>(null)

  useEffect(() => {
    attempt.current = null
  }, [slot.startsAt])

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    const v: Record<string, string> = {}
    if (!name.trim()) v['customer.name'] = 'Please enter your name'
    if (phone.trim() && !PHONE_RE.test(phone.trim())) v['customer.phone'] = 'Enter a valid phone number'
    if (email.trim() && !/^\S+@\S+\.\S+$/.test(email.trim())) v['customer.email'] = 'Enter a valid e-mail address'
    if (!phone.trim() && !email.trim()) v['customer.phone'] = 'Enter a phone number or an e-mail so we can reach you'
    setErrors(v)
    setError(null)
    if (Object.keys(v).length) return

    const body = {
      serviceId: service.id,
      staffId,
      startsAt: slot.startsAt,
      customer: { name: name.trim(), phone: phone.trim() || undefined, email: email.trim() || undefined },
      note: note.trim() || undefined,
    }
    const json = JSON.stringify(body)
    if (!attempt.current || attempt.current.body !== json) attempt.current = { key: uuid(), body: json }

    setBusy(true)
    try {
      const booking = await publicApi.book(business.slug, body, attempt.current.key)
      attempt.current = null
      onBooked(booking)
    } catch (err) {
      if (err instanceof ApiError && err.status === 409) {
        attempt.current = null
        onConflict()
        return
      }
      if (err instanceof ApiError && err.status < 500 && err.status !== 429 && err.status !== 408) {
        // the request was rejected: a corrected retry is a new attempt
        attempt.current = null
        setErrors(err.fieldErrors)
        setError(errorMessage(err))
      } else if (err instanceof ApiError && err.status === 429) {
        setError(errorMessage(err))
      } else {
        setError(`${errorMessage(err)}. Your booking may not have gone through; tap Confirm again, you will not be booked twice.`)
      }
    } finally {
      setBusy(false)
    }
  }

  return (
    <section aria-labelledby="h-details">
      <h2 id="h-details" className="mb-3 text-lg font-semibold text-slate-900">
        Your details
      </h2>
      <PublicCard>
        <form onSubmit={submit} className="space-y-4" noValidate>
          {error && <Alert>{error}</Alert>}
          <Field label="Full name" htmlFor="c-name" error={errors['customer.name']}>
            <Input id="c-name" autoComplete="name" maxLength={120} className="py-3 text-base" value={name} onChange={(e) => setName(e.target.value)} invalid={!!errors['customer.name']} />
          </Field>
          <Field label="Phone" htmlFor="c-phone" error={errors['customer.phone']}>
            <Input id="c-phone" type="tel" autoComplete="tel" inputMode="tel" maxLength={40} placeholder="+90 5xx xxx xx xx" className="py-3 text-base" value={phone} onChange={(e) => setPhone(e.target.value)} invalid={!!errors['customer.phone']} />
          </Field>
          <Field label="E-mail" htmlFor="c-email" error={errors['customer.email']} hint="We send your confirmation and a link to change the booking.">
            <Input id="c-email" type="email" autoComplete="email" inputMode="email" maxLength={320} className="py-3 text-base" value={email} onChange={(e) => setEmail(e.target.value)} invalid={!!errors['customer.email']} />
          </Field>
          <Field label="Note for the business (optional)" htmlFor="c-note" error={errors.note}>
            <Textarea id="c-note" rows={2} maxLength={1000} className="text-base" value={note} onChange={(e) => setNote(e.target.value)} />
          </Field>
          <div className="rounded-xl bg-slate-50 p-4 text-sm">
            <div className="flex justify-between gap-3">
              <span className="text-slate-600">{service.name}</span>
              <span className="font-semibold tabular-nums text-slate-900">{formatMoney(service.price, service.currency)}</span>
            </div>
            <p className="mt-1 text-xs text-slate-500">Pay at the venue. Free cancellation up to {business.rules.cancellationCutoffHours} hours before.</p>
          </div>
          <BigButton type="submit" loading={busy}>
            Confirm booking
          </BigButton>
        </form>
      </PublicCard>
      <BackLink onClick={onBack} />
    </section>
  )
}

function Success({ business, booking }: { business: PublicBusiness; booking: BookingResponse }) {
  const tz = booking.timezone || business.timezone
  const managePath = `/manage/${booking.manageToken}`
  const manageUrl = booking.manageUrl || `${window.location.origin}${managePath}`
  const event: IcsEvent = {
    uid: `appointment-${booking.id}@slotly`,
    start: booking.startsAt,
    end: booking.endsAt,
    title: `${booking.service.name ?? 'Appointment'} at ${business.name}`,
    description: [booking.staff.name && `With ${booking.staff.name}`, business.phone && `Phone: ${business.phone}`, `Change or cancel: ${manageUrl}`]
      .filter(Boolean)
      .join('\n'),
    location: business.address,
    url: manageUrl,
  }

  return (
    <PublicShell>
      <div className="text-center">
        <span className="mx-auto flex h-16 w-16 items-center justify-center rounded-full bg-emerald-100 text-emerald-700">
          <Icon d={icons.check} className="h-8 w-8" />
        </span>
        <h1 className="mt-4 text-2xl font-semibold tracking-tight text-slate-900">You are booked</h1>
        <p className="mt-1 text-sm text-slate-600">See you soon, {booking.customerName.split(' ')[0]}.</p>
      </div>

      <PublicCard className="mt-6">
        <p className="text-sm text-slate-500">{business.name}</p>
        <p className="mt-1 text-lg font-semibold text-slate-900">{booking.service.name}</p>
        <p className="mt-3 text-base font-medium text-slate-900">{formatLongDate(booking.startsAt, tz)}</p>
        <p className="text-2xl font-semibold tabular-nums text-indigo-700">{formatTimeRange(booking.startsAt, booking.endsAt, tz)}</p>
        <p className="mt-1 text-xs text-slate-500">{timeZoneLabel(tz)}</p>
        <dl className="mt-4 space-y-1.5 border-t border-slate-100 pt-4 text-sm">
          {booking.staff.name && (
            <div className="flex justify-between gap-3">
              <dt className="text-slate-500">With</dt>
              <dd className="font-medium text-slate-900">{booking.staff.name}</dd>
            </div>
          )}
          <div className="flex justify-between gap-3">
            <dt className="text-slate-500">Price</dt>
            <dd className="font-medium tabular-nums text-slate-900">{formatMoney(booking.price, booking.currency)}</dd>
          </div>
          {business.address && (
            <div className="flex justify-between gap-3">
              <dt className="text-slate-500">Where</dt>
              <dd className="text-right font-medium text-slate-900">{business.address}</dd>
            </div>
          )}
        </dl>
      </PublicCard>

      <div className="mt-4 grid gap-3 sm:grid-cols-2">
        <BigButton variant="secondary" onClick={() => downloadIcs(event, `${business.slug}-appointment.ics`)}>
          <Icon d={icons.calendar} /> Add to calendar
        </BigButton>
        <a
          href={googleCalendarUrl(event)}
          target="_blank"
          rel="noreferrer"
          className="inline-flex min-h-12 items-center justify-center gap-2 rounded-xl bg-white px-5 text-base font-semibold text-slate-800 ring-1 ring-inset ring-slate-300 hover:bg-slate-50"
        >
          Google Calendar
        </a>
      </div>

      <PublicCard className="mt-4">
        <p className="text-sm font-semibold text-slate-900">Need to change something?</p>
        <p className="mt-1 text-sm text-slate-600">
          Keep this link to reschedule or cancel up to {business.rules.cancellationCutoffHours} hours before. We also sent it with
          your confirmation.
        </p>
        <div className="mt-3 flex items-center gap-2 rounded-lg bg-slate-50 px-3 py-2 ring-1 ring-inset ring-slate-200">
          <code className="min-w-0 flex-1 truncate font-mono text-xs text-slate-700">{manageUrl}</code>
          <CopyButton text={manageUrl} />
        </div>
        <Link to={managePath} className="mt-3 inline-flex min-h-11 items-center text-sm font-semibold text-indigo-700 hover:text-indigo-900">
          Manage booking
        </Link>
      </PublicCard>
    </PublicShell>
  )
}
