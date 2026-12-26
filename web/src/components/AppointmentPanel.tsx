import { useEffect, useState } from 'react'
import { errorMessage } from '../api/client'
import { appointmentsApi } from '../api/endpoints'
import type { Appointment, AppointmentStatus } from '../api/types'
import { useBusiness } from '../lib/business'
import { formatDateTime, formatLongDate, formatMinutes, formatMoney, formatTimeRange, timeZoneLabel } from '../lib/format'
import { SidePanel } from './Modal'
import { StatusBadge } from './status'
import { useToast } from './Toast'
import { Alert, Badge, Button, Icon, icons, Textarea } from './ui'

const ACTIONS: { status: AppointmentStatus; label: string; variant: 'primary' | 'secondary' | 'danger' }[] = [
  { status: 'COMPLETED', label: 'Mark completed', variant: 'primary' },
  { status: 'NO_SHOW', label: 'No-show', variant: 'secondary' },
  { status: 'CANCELLED', label: 'Cancel appointment', variant: 'danger' },
]

/** Details of one appointment with status actions and the internal note. */
export function AppointmentPanel({
  appointment,
  onClose,
  onChange,
}: {
  appointment: Appointment
  onClose: () => void
  onChange: (a: Appointment) => void
}) {
  const { business } = useBusiness()
  const tz = business.timezone
  const toast = useToast()
  const a = appointment
  const [note, setNote] = useState(a.internalNote ?? '')
  const [savingNote, setSavingNote] = useState(false)
  const [pending, setPending] = useState<AppointmentStatus | null>(null)
  const [confirmCancel, setConfirmCancel] = useState(false)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    setNote(a.internalNote ?? '')
    setConfirmCancel(false)
    setError(null)
  }, [a.id, a.internalNote])

  const duration = Math.round((new Date(a.endsAt).getTime() - new Date(a.startsAt).getTime()) / 60_000)

  const setStatus = async (status: AppointmentStatus) => {
    setPending(status)
    setError(null)
    try {
      const updated = await appointmentsApi.setStatus(business.id, a.id, status)
      onChange(updated)
      setConfirmCancel(false)
      toast(status === 'CANCELLED' ? 'Appointment cancelled' : status === 'COMPLETED' ? 'Marked as completed' : 'Marked as no-show')
    } catch (e) {
      setError(errorMessage(e))
    } finally {
      setPending(null)
    }
  }

  const saveNote = async () => {
    setSavingNote(true)
    setError(null)
    try {
      onChange(await appointmentsApi.setInternalNote(business.id, a.id, note.trim() || undefined))
      toast('Note saved')
    } catch (e) {
      setError(errorMessage(e))
    } finally {
      setSavingNote(false)
    }
  }

  return (
    <SidePanel title={a.service.name ?? 'Appointment'} onClose={onClose}>
      <div className="space-y-6 p-5">
        <div className="flex flex-wrap items-center gap-2">
          <StatusBadge status={a.status} />
          <Badge tone={a.source === 'ONLINE' ? 'blue' : 'gray'}>{a.source === 'ONLINE' ? 'Booked online' : 'Added by staff'}</Badge>
        </div>

        <div className="rounded-lg bg-slate-50 p-4">
          <p className="text-sm text-slate-500">{formatLongDate(a.startsAt, tz)}</p>
          <p className="mt-0.5 text-2xl font-semibold tabular-nums text-slate-900">{formatTimeRange(a.startsAt, a.endsAt, tz)}</p>
          <p className="mt-1 text-xs text-slate-500">
            {formatMinutes(duration)} with {a.staff.name ?? 'staff'} - {timeZoneLabel(tz)}
          </p>
          <p className="mt-2 text-sm font-medium text-slate-800">{formatMoney(a.price, a.currency)}</p>
        </div>

        {error && <Alert>{error}</Alert>}

        <section>
          <h3 className="text-xs font-semibold uppercase tracking-wide text-slate-500">Customer</h3>
          <p className="mt-2 text-base font-medium text-slate-900">{a.customer.name}</p>
          <ul className="mt-2 space-y-1.5 text-sm">
            {a.customer.phone && (
              <li>
                <a href={`tel:${a.customer.phone.replace(/[^+0-9]/g, '')}`} className="inline-flex items-center gap-2 text-indigo-700 hover:text-indigo-900">
                  <Icon d={icons.phone} className="h-4 w-4" /> {a.customer.phone}
                </a>
              </li>
            )}
            {a.customer.email && (
              <li>
                <a href={`mailto:${a.customer.email}`} className="inline-flex items-center gap-2 break-all text-indigo-700 hover:text-indigo-900">
                  <Icon d={icons.mail} className="h-4 w-4" /> {a.customer.email}
                </a>
              </li>
            )}
          </ul>
          {a.note && (
            <div className="mt-3 rounded-md border-l-2 border-indigo-300 bg-indigo-50/50 px-3 py-2 text-sm text-slate-700">
              <span className="block text-xs font-medium text-slate-500">Customer note</span>
              {a.note}
            </div>
          )}
        </section>

        {a.status === 'CONFIRMED' && (
          <section>
            <h3 className="text-xs font-semibold uppercase tracking-wide text-slate-500">Status</h3>
            {confirmCancel ? (
              <div className="mt-2 space-y-3 rounded-md bg-red-50 p-3 ring-1 ring-inset ring-red-200">
                <p className="text-sm text-red-900">Cancel this appointment? The time becomes free again and the customer is notified.</p>
                <div className="flex gap-2">
                  <Button onClick={() => setConfirmCancel(false)}>Keep</Button>
                  <Button variant="danger" loading={pending === 'CANCELLED'} onClick={() => void setStatus('CANCELLED')}>
                    Yes, cancel
                  </Button>
                </div>
              </div>
            ) : (
              <div className="mt-2 flex flex-wrap gap-2">
                {ACTIONS.map((act) => (
                  <Button
                    key={act.status}
                    variant={act.variant}
                    loading={pending === act.status}
                    disabled={pending !== null}
                    onClick={() => (act.status === 'CANCELLED' ? setConfirmCancel(true) : void setStatus(act.status))}
                  >
                    {act.label}
                  </Button>
                ))}
              </div>
            )}
          </section>
        )}

        <section>
          <label htmlFor="internal-note" className="text-xs font-semibold uppercase tracking-wide text-slate-500">
            Internal note
          </label>
          <Textarea
            id="internal-note"
            className="mt-2"
            maxLength={2000}
            rows={3}
            value={note}
            placeholder="Only visible to your team"
            onChange={(e) => setNote(e.target.value)}
          />
          <div className="mt-2 flex justify-end">
            <Button onClick={saveNote} loading={savingNote} disabled={note === (a.internalNote ?? '')}>
              Save note
            </Button>
          </div>
        </section>

        <p className="border-t border-slate-100 pt-4 text-xs text-slate-400">
          Created {formatDateTime(a.createdAt, tz)}
          {a.cancelledAt && <> - cancelled {formatDateTime(a.cancelledAt, tz)}</>}
        </p>
      </div>
    </SidePanel>
  )
}
