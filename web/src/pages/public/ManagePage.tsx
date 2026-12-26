import { useState } from 'react'
import { Link, useParams } from 'react-router'
import { errorMessage, isConflict } from '../../api/client'
import { publicApi } from '../../api/endpoints'
import type { ManageView, SlotView } from '../../api/types'
import { DateStrip } from '../../components/DateStrip'
import { SlotGrid } from '../../components/SlotGrid'
import { Alert, Icon, icons, Loading } from '../../components/ui'
import { STATUS_LABEL } from '../../components/status'
import {
  formatDateTime,
  formatLongDate,
  formatMoney,
  formatTimeRange,
  localDateOf,
  timeZoneLabel,
  todayIn,
} from '../../lib/format'
import { useAsync, useDocumentTitle } from '../../lib/hooks'
import { downloadIcs } from '../../lib/ics'
import { BigButton, BusinessHeader, PublicCard, PublicError, PublicShell } from './PublicShell'

type Mode = 'view' | 'cancel' | 'reschedule'

export function ManagePage() {
  const { token = '' } = useParams()
  useDocumentTitle('Your appointment')
  const view = useAsync(() => publicApi.manage(token), [token])

  if (view.loading && !view.data) {
    return (
      <PublicShell>
        <Loading />
      </PublicShell>
    )
  }
  if (!view.data) {
    const notFound = view.error && /not found/i.test(view.error)
    return (
      <PublicError title={notFound ? 'Appointment not found' : 'Could not load your appointment'}>
        {notFound ? 'This link is not valid. Check the confirmation message you received, or contact the business.' : view.error}
      </PublicError>
    )
  }
  return <Manage token={token} initial={view.data} />
}

function Manage({ token, initial }: { token: string; initial: ManageView }) {
  const [a, setA] = useState(initial)
  const [mode, setMode] = useState<Mode>('view')
  const [notice, setNotice] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const tz = a.timezone
  const past = new Date(a.endsAt).getTime() < Date.now()

  const open = (next: Mode) => {
    setMode(next)
    setNotice(null)
    setError(null)
  }

  const cancel = async () => {
    setBusy(true)
    setError(null)
    try {
      setA(await publicApi.cancel(token))
      setMode('view')
      setNotice('Your appointment has been cancelled.')
    } catch (e) {
      setError(errorMessage(e))
      // the cutoff may have passed meanwhile: refresh what the customer can do
      if (isConflict(e)) publicApi.manage(token).then(setA, () => {})
    } finally {
      setBusy(false)
    }
  }

  return (
    <PublicShell>
      <BusinessHeader name={a.business.name} address={a.business.address} phone={a.business.phone} />

      {notice && (
        <div className="mb-4">
          <Alert tone="info">{notice}</Alert>
        </div>
      )}
      {error && (
        <div className="mb-4">
          <Alert>{error}</Alert>
        </div>
      )}

      <PublicCard>
        <div className="flex items-start justify-between gap-3">
          <div>
            <p className="text-sm text-slate-500">Your appointment</p>
            <p className="mt-0.5 text-lg font-semibold text-slate-900">{a.service.name}</p>
          </div>
          <StatusPill status={a.status} past={past} />
        </div>
        <p className={`mt-4 text-base font-medium ${a.status === 'CANCELLED' ? 'text-slate-400 line-through' : 'text-slate-900'}`}>
          {formatLongDate(a.startsAt, tz)}
        </p>
        <p className={`text-2xl font-semibold tabular-nums ${a.status === 'CANCELLED' ? 'text-slate-400 line-through' : 'text-indigo-700'}`}>
          {formatTimeRange(a.startsAt, a.endsAt, tz)}
        </p>
        <p className="mt-1 text-xs text-slate-500">{timeZoneLabel(tz)}</p>
        <dl className="mt-4 space-y-1.5 border-t border-slate-100 pt-4 text-sm">
          <Row label="Name" value={a.customerName} />
          {a.staff.name && <Row label="With" value={a.staff.name} />}
          <Row label="Price" value={formatMoney(a.price, a.currency)} />
          {a.note && <Row label="Your note" value={a.note} />}
        </dl>
      </PublicCard>

      {a.status === 'CONFIRMED' && mode === 'view' && (
        <div className="mt-4 space-y-3">
          {a.canChange ? (
            <>
              <div className="grid gap-3 sm:grid-cols-2">
                <BigButton onClick={() => open('reschedule')}>Reschedule</BigButton>
                <BigButton variant="danger" onClick={() => open('cancel')}>
                  Cancel appointment
                </BigButton>
              </div>
              <p className="text-center text-xs text-slate-500">You can change this booking online until {formatDateTime(a.changeDeadline, tz)}.</p>
            </>
          ) : (
            !past && (
              <Alert tone="warning">
                Online changes closed at {formatDateTime(a.changeDeadline, tz)}.{' '}
                {a.business.phone ? (
                  <>
                    Please call{' '}
                    <a className="font-semibold underline" href={`tel:${a.business.phone.replace(/[^+0-9]/g, '')}`}>
                      {a.business.phone}
                    </a>{' '}
                    to make changes.
                  </>
                ) : (
                  'Please contact the business to make changes.'
                )}
              </Alert>
            )
          )}
          {!past && (
            <button
              type="button"
              onClick={() =>
                downloadIcs({
                  uid: `appointment-${a.id}@slotly`,
                  start: a.startsAt,
                  end: a.endsAt,
                  title: `${a.service.name ?? 'Appointment'} at ${a.business.name}`,
                  location: a.business.address,
                  url: window.location.href,
                  description: `Change or cancel: ${window.location.href}`,
                })
              }
              className="mx-auto flex min-h-11 items-center gap-2 text-sm font-medium text-indigo-700 hover:text-indigo-900"
            >
              <Icon d={icons.calendar} className="h-4 w-4" /> Add to calendar
            </button>
          )}
        </div>
      )}

      {mode === 'cancel' && (
        <PublicCard className="mt-4 border-red-200">
          <p className="text-base font-semibold text-slate-900">Cancel this appointment?</p>
          <p className="mt-1 text-sm text-slate-600">The time will be released for other customers. This cannot be undone.</p>
          <div className="mt-4 grid gap-3 sm:grid-cols-2">
            <BigButton variant="secondary" onClick={() => setMode('view')}>
              Keep it
            </BigButton>
            <BigButton variant="danger" loading={busy} onClick={cancel}>
              Yes, cancel
            </BigButton>
          </div>
        </PublicCard>
      )}

      {mode === 'reschedule' && (
        <Reschedule
          token={token}
          appointment={a}
          onCancel={() => setMode('view')}
          onDone={(next) => {
            setA(next)
            setMode('view')
            setNotice(`Moved to ${formatLongDate(next.startsAt, tz)}, ${formatTimeRange(next.startsAt, next.endsAt, tz)}.`)
          }}
          onRefresh={setA}
        />
      )}

      {a.status === 'CANCELLED' && (
        <div className="mt-6 text-center">
          <Link to={`/book/${a.business.slug}`} className="inline-flex min-h-11 items-center font-semibold text-indigo-700 hover:text-indigo-900">
            Book a new appointment
          </Link>
        </div>
      )}
    </PublicShell>
  )
}

function Row({ label, value }: { label: string; value: string }) {
  return (
    <div className="flex justify-between gap-3">
      <dt className="shrink-0 text-slate-500">{label}</dt>
      <dd className="text-right font-medium text-slate-900">{value}</dd>
    </div>
  )
}

function StatusPill({ status, past }: { status: ManageView['status']; past: boolean }) {
  const label = status === 'CONFIRMED' && past ? 'Past' : status === 'CONFIRMED' ? 'Confirmed' : STATUS_LABEL[status]
  const style =
    status === 'CANCELLED'
      ? 'bg-slate-100 text-slate-600'
      : status === 'CONFIRMED' && !past
        ? 'bg-emerald-50 text-emerald-800'
        : 'bg-slate-100 text-slate-700'
  return <span className={`shrink-0 rounded-full px-3 py-1 text-xs font-semibold ${style}`}>{label}</span>
}

function Reschedule({
  token,
  appointment,
  onCancel,
  onDone,
  onRefresh,
}: {
  token: string
  appointment: ManageView
  onCancel: () => void
  onDone: (v: ManageView) => void
  onRefresh: (v: ManageView) => void
}) {
  const tz = appointment.timezone
  const today = todayIn(tz)
  const biz = useAsync(() => publicApi.business(appointment.business.slug), [appointment.business.slug])
  const [date, setDate] = useState(() => {
    const current = localDateOf(appointment.startsAt, tz)
    return current >= today ? current : today
  })
  const [slot, setSlot] = useState<SlotView | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const slots = useAsync(
    // this endpoint ignores the appointment itself, so times overlapping it are offered too
    () => publicApi.rescheduleAvailability(token, date),
    [token, date],
  )
  const maxDays = biz.data?.rules.maxDaysAhead ?? 30
  // the current time is not a "new" option
  const visible = slots.data && { ...slots.data, slots: slots.data.slots.filter((s) => s.startsAt !== appointment.startsAt) }

  const confirm = async () => {
    if (!slot) return
    setBusy(true)
    setError(null)
    try {
      onDone(await publicApi.reschedule(token, slot.startsAt))
    } catch (e) {
      setError(errorMessage(e))
      if (isConflict(e)) {
        setSlot(null)
        void slots.reload()
        publicApi.manage(token).then(onRefresh, () => {})
      }
    } finally {
      setBusy(false)
    }
  }

  return (
    <section className="mt-4" aria-labelledby="h-resched">
      <div className="mb-3 flex flex-wrap items-baseline justify-between gap-x-3">
        <h2 id="h-resched" className="text-lg font-semibold text-slate-900">
          Choose a new time
        </h2>
        <p className="text-xs text-slate-500">Times in {timeZoneLabel(tz)}</p>
      </div>
      {error && (
        <div className="mb-3">
          <Alert>{/slot was just taken/i.test(error) ? 'That time was just taken. Please pick another one.' : error}</Alert>
        </div>
      )}
      <PublicCard className="space-y-5">
        <DateStrip
          start={today}
          count={maxDays + 1}
          value={date}
          today={today}
          onChange={(d) => {
            setDate(d)
            setSlot(null)
          }}
        />
        <SlotGrid slots={visible || undefined} loading={slots.loading} error={slots.error} selected={slot?.startsAt ?? null} onSelect={setSlot} />
        {slot && (
          <p className="rounded-lg bg-indigo-50 px-4 py-3 text-sm text-indigo-900">
            New time: <span className="font-semibold">{formatLongDate(slot.startsAt, tz)}, {formatTimeRange(slot.startsAt, slot.endsAt, tz)}</span>
          </p>
        )}
        <div className="grid gap-3 sm:grid-cols-2">
          <BigButton variant="secondary" onClick={onCancel}>
            Back
          </BigButton>
          <BigButton disabled={!slot} loading={busy} onClick={confirm}>
            Confirm new time
          </BigButton>
        </div>
      </PublicCard>
    </section>
  )
}
