import { useEffect, useMemo, useState, type FormEvent } from 'react'
import { ApiError, errorMessage, isConflict } from '../api/client'
import { appointmentsApi } from '../api/endpoints'
import type { Appointment, Service, SlotView, Staff } from '../api/types'
import { useBusiness } from '../lib/business'
import { formatMinutes, formatMoney, timeZoneLabel } from '../lib/format'
import { useAsync } from '../lib/hooks'
import { Modal } from './Modal'
import { SlotGrid } from './SlotGrid'
import { Alert, Button, Field, Input, Select, Textarea } from './ui'

/** Phone booking or walk-in. Uses the admin availability (no minimum notice). */
export function NewAppointmentModal({
  services,
  staff,
  initialDate,
  initialStaffId,
  initialTime,
  onClose,
  onCreated,
}: {
  services: Service[]
  staff: Staff[]
  initialDate: string
  initialStaffId?: number
  /** "HH:mm" to preselect when that slot is free. */
  initialTime?: string
  onClose: () => void
  onCreated: (a: Appointment) => void
}) {
  const { business } = useBusiness()
  const bookable = useMemo(() => services.filter((s) => s.staffIds.length > 0), [services])
  const firstService =
    bookable.find((s) => s.active && (!initialStaffId || s.staffIds.includes(initialStaffId))) ?? bookable[0]
  const [serviceId, setServiceId] = useState<number | undefined>(firstService?.id)
  const service = bookable.find((s) => s.id === serviceId)
  const candidates = staff.filter((s) => service?.staffIds.includes(s.id))
  const [staffId, setStaffId] = useState<number | undefined>(
    initialStaffId && firstService?.staffIds.includes(initialStaffId) ? initialStaffId : candidates[0]?.id,
  )
  const [date, setDate] = useState(initialDate)
  const [slot, setSlot] = useState<SlotView | null>(null)
  const [wantedTime, setWantedTime] = useState(initialTime)
  const [name, setName] = useState('')
  const [phone, setPhone] = useState('')
  const [email, setEmail] = useState('')
  const [note, setNote] = useState('')
  const [internalNote, setInternalNote] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [conflict, setConflict] = useState(false)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [busy, setBusy] = useState(false)

  // keep the staff choice valid for the service
  useEffect(() => {
    if (service && (!staffId || !service.staffIds.includes(staffId))) setStaffId(candidates[0]?.id)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [serviceId])

  const slots = useAsync(
    async () => (serviceId && staffId && date ? appointmentsApi.availability(business.id, serviceId, date, staffId) : undefined),
    [business.id, serviceId, staffId, date],
  )

  useEffect(() => {
    if (!slots.data) return
    setSlot((current) => {
      const keep = current && slots.data!.slots.find((s) => s.startsAt === current.startsAt)
      if (keep) return keep
      const wanted = wantedTime && slots.data!.slots.find((s) => s.localTime === wantedTime)
      return wanted || null
    })
  }, [slots.data, wantedTime])

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    setConflict(false)
    setFieldErrors({})
    if (!service || !staffId || !slot) {
      setError('Choose a service, staff member and time')
      return
    }
    if (!name.trim()) {
      setFieldErrors({ 'customer.name': 'Enter the customer name' })
      return
    }
    if (!phone.trim() && !email.trim()) {
      setError('Enter a phone number or an e-mail so the customer can be reached')
      return
    }
    setBusy(true)
    try {
      const created = await appointmentsApi.create(business.id, {
        serviceId: service.id,
        staffId,
        startsAt: slot.startsAt,
        customer: { name: name.trim(), phone: phone.trim() || undefined, email: email.trim() || undefined },
        note: note.trim() || undefined,
        internalNote: internalNote.trim() || undefined,
      })
      onCreated(created)
    } catch (err) {
      if (isConflict(err)) {
        setConflict(true)
        setSlot(null)
        setWantedTime(undefined)
        void slots.reload()
      } else {
        setError(errorMessage(err))
        if (err instanceof ApiError) setFieldErrors(err.fieldErrors)
      }
    } finally {
      setBusy(false)
    }
  }

  if (bookable.length === 0) {
    return (
      <Modal title="New appointment" onClose={onClose}>
        <div className="p-5">
          <Alert tone="info">Add a service and assign at least one staff member to it before booking appointments.</Alert>
        </div>
      </Modal>
    )
  }

  return (
    <Modal title="New appointment" onClose={onClose} size="lg">
      <form onSubmit={submit} noValidate>
        <div className="max-h-[70vh] space-y-5 overflow-y-auto p-5">
          {error && <Alert>{error}</Alert>}
          {conflict && (
            <Alert tone="warning">That time was just taken. The free times below have been refreshed; pick another one.</Alert>
          )}
          <div className="grid gap-4 sm:grid-cols-3">
            <Field label="Service" htmlFor="na-service">
              <Select id="na-service" value={serviceId ?? ''} onChange={(e) => setServiceId(Number(e.target.value))}>
                {bookable.map((s) => (
                  <option key={s.id} value={s.id}>
                    {s.name} ({formatMinutes(s.durationMinutes)}){s.active ? '' : ' - hidden'}
                  </option>
                ))}
              </Select>
            </Field>
            <Field label="Staff" htmlFor="na-staff">
              <Select id="na-staff" value={staffId ?? ''} onChange={(e) => setStaffId(Number(e.target.value))}>
                {candidates.map((s) => (
                  <option key={s.id} value={s.id}>
                    {s.name}
                  </option>
                ))}
              </Select>
            </Field>
            <Field label="Date" htmlFor="na-date">
              <Input id="na-date" type="date" value={date} onChange={(e) => e.target.value && setDate(e.target.value)} />
            </Field>
          </div>

          <div>
            <div className="mb-2 flex items-baseline justify-between gap-2">
              <p className="text-sm font-medium text-slate-700">Time</p>
              <p className="text-xs text-slate-500">{timeZoneLabel(business.timezone)}</p>
            </div>
            <SlotGrid
              compact
              slots={slots.data}
              loading={slots.loading}
              error={slots.error}
              selected={slot?.startsAt ?? null}
              onSelect={(s) => {
                setSlot(s)
                setConflict(false)
              }}
              emptyText="No free time for this staff member on this day."
            />
            {service && slot && (
              <p className="mt-2 text-xs text-slate-500">
                {slot.localTime}, {formatMinutes(service.durationMinutes)}, {formatMoney(service.price, service.currency)}
              </p>
            )}
          </div>

          <fieldset className="space-y-4 border-t border-slate-200 pt-5">
            <legend className="text-sm font-semibold text-slate-900">Customer</legend>
            <Field label="Name" htmlFor="na-name" error={fieldErrors['customer.name']}>
              <Input id="na-name" autoComplete="off" maxLength={120} value={name} onChange={(e) => setName(e.target.value)} invalid={!!fieldErrors['customer.name']} />
            </Field>
            <div className="grid gap-4 sm:grid-cols-2">
              <Field label="Phone" htmlFor="na-phone" error={fieldErrors['customer.phone']}>
                <Input id="na-phone" type="tel" autoComplete="off" maxLength={40} value={phone} onChange={(e) => setPhone(e.target.value)} invalid={!!fieldErrors['customer.phone']} />
              </Field>
              <Field label="E-mail" htmlFor="na-email" error={fieldErrors['customer.email']}>
                <Input id="na-email" type="email" autoComplete="off" value={email} onChange={(e) => setEmail(e.target.value)} invalid={!!fieldErrors['customer.email']} />
              </Field>
            </div>
            <Field label="Customer note" htmlFor="na-note" error={fieldErrors.note}>
              <Textarea id="na-note" rows={2} maxLength={1000} value={note} onChange={(e) => setNote(e.target.value)} />
            </Field>
            <Field label="Internal note" htmlFor="na-inote" error={fieldErrors.internalNote} hint="Only visible to your team.">
              <Textarea id="na-inote" rows={2} maxLength={2000} value={internalNote} onChange={(e) => setInternalNote(e.target.value)} />
            </Field>
          </fieldset>
        </div>
        <div className="flex items-center justify-between gap-2 border-t border-slate-200 px-5 py-3">
          <p className="hidden text-xs text-slate-500 sm:block">The customer gets a confirmation with their manage link.</p>
          <div className="flex gap-2">
            <Button onClick={onClose}>Cancel</Button>
            <Button type="submit" variant="primary" loading={busy} disabled={!slot}>
              Book appointment
            </Button>
          </div>
        </div>
      </form>
    </Modal>
  )
}
