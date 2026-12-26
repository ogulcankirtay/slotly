import { useEffect, useState, type FormEvent } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { ApiError, errorMessage } from '../api/client'
import { servicesApi, staffApi } from '../api/endpoints'
import { DAYS, type DayOfWeek, type Service, type Staff, type TimeOff, type WorkingHoursEntry } from '../api/types'
import { CopyButton } from '../components/CopyButton'
import { Modal } from '../components/Modal'
import { useToast } from '../components/Toast'
import {
  Alert,
  Badge,
  Button,
  Card,
  CardHeader,
  Checkbox,
  EmptyState,
  Field,
  Icon,
  IconButton,
  icons,
  Input,
  Loading,
  PageHeader,
} from '../components/ui'
import { useBusiness } from '../lib/business'
import { dayLabel, formatDay, parseHm, timeZoneLabel, todayIn } from '../lib/format'
import { useAsync, useDocumentTitle } from '../lib/hooks'

export function StaffDetail() {
  const { id } = useParams()
  const staffId = Number(id)
  const { business } = useBusiness()
  const navigate = useNavigate()
  const toast = useToast()
  const member = useAsync(() => staffApi.get(business.id, staffId), [business.id, staffId])
  const services = useAsync(() => servicesApi.list(business.id), [business.id])
  const [deleting, setDeleting] = useState(false)
  useDocumentTitle(member.data?.name ?? 'Staff')

  if (member.loading) return <Loading />
  if (!member.data) {
    return (
      <div className="space-y-4">
        <Alert>{member.error ?? 'Staff member not found'}</Alert>
        <Link to="/staff" className="text-sm font-medium text-indigo-700">
          Back to staff
        </Link>
      </div>
    )
  }
  const s = member.data
  const update = (next: Staff) => member.setData(next)

  return (
    <div>
      <nav className="mb-2 text-sm">
        <Link to="/staff" className="text-slate-500 hover:text-slate-900">
          Staff
        </Link>
        <span className="mx-1.5 text-slate-300">/</span>
        <span className="text-slate-700">{s.name}</span>
      </nav>
      <PageHeader
        title={
          <span className="flex items-center gap-3">
            {s.name} {!s.active && <Badge>Inactive</Badge>}
          </span>
        }
        subtitle={s.email}
        actions={
          <Button variant="danger" onClick={() => setDeleting(true)}>
            Delete
          </Button>
        }
      />

      <div className="grid gap-6 xl:grid-cols-5">
        <div className="space-y-6 xl:col-span-3">
          <WorkingHoursEditor staff={s} onSaved={update} />
          <TimeOffCard staff={s} />
        </div>
        <div className="space-y-6 xl:col-span-2">
          <ProfileCard staff={s} services={services.data ?? []} onSaved={update} />
          <IcalCard staff={s} onSaved={update} />
        </div>
      </div>

      {deleting && (
        <Modal title="Delete staff member" onClose={() => setDeleting(false)}>
          <DeleteStaff
            staff={s}
            onCancel={() => setDeleting(false)}
            onDeleted={() => {
              toast(`${s.name} deleted`)
              navigate('/staff', { replace: true })
            }}
          />
        </Modal>
      )}
    </div>
  )
}

function DeleteStaff({ staff, onCancel, onDeleted }: { staff: Staff; onCancel: () => void; onDeleted: () => void }) {
  const { business } = useBusiness()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  return (
    <>
      <div className="space-y-3 p-5 text-sm text-slate-600">
        {error && <Alert>{error}</Alert>}
        <p>
          Delete <span className="font-semibold text-slate-900">{staff.name}</span>? If they have appointments, mark them
          inactive instead so their history is kept.
        </p>
      </div>
      <div className="flex justify-end gap-2 border-t border-slate-200 px-5 py-3">
        <Button onClick={onCancel}>Keep</Button>
        <Button
          variant="danger"
          loading={busy}
          onClick={async () => {
            setBusy(true)
            setError(null)
            try {
              await staffApi.remove(business.id, staff.id)
              onDeleted()
            } catch (e) {
              setError(errorMessage(e))
              setBusy(false)
            }
          }}
        >
          Delete
        </Button>
      </div>
    </>
  )
}

// ---- profile ---------------------------------------------------------------

function ProfileCard({ staff, services, onSaved }: { staff: Staff; services: Service[]; onSaved: (s: Staff) => void }) {
  const { business } = useBusiness()
  const toast = useToast()
  const [name, setName] = useState(staff.name)
  const [email, setEmail] = useState(staff.email ?? '')
  const [active, setActive] = useState(staff.active)
  const [serviceIds, setServiceIds] = useState<number[]>(staff.serviceIds)
  const [error, setError] = useState<string | null>(null)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [busy, setBusy] = useState(false)

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    setBusy(true)
    setError(null)
    setFieldErrors({})
    try {
      onSaved(await staffApi.update(business.id, staff.id, { name: name.trim(), email: email.trim() || undefined, active, serviceIds }))
      toast('Profile saved')
    } catch (err) {
      setError(errorMessage(err))
      if (err instanceof ApiError) setFieldErrors(err.fieldErrors)
    } finally {
      setBusy(false)
    }
  }

  return (
    <Card>
      <CardHeader title="Profile" />
      <form onSubmit={submit} className="space-y-4 p-4" noValidate>
        {error && <Alert>{error}</Alert>}
        <Field label="Name" htmlFor="p-name" error={fieldErrors.name}>
          <Input id="p-name" maxLength={120} value={name} onChange={(e) => setName(e.target.value)} invalid={!!fieldErrors.name} />
        </Field>
        <Field label="E-mail" htmlFor="p-email" error={fieldErrors.email}>
          <Input id="p-email" type="email" value={email} onChange={(e) => setEmail(e.target.value)} invalid={!!fieldErrors.email} />
        </Field>
        <Checkbox label="Active" description="Inactive staff cannot be booked." checked={active} onChange={(e) => setActive(e.target.checked)} />
        <fieldset>
          <legend className="mb-2 text-sm font-medium text-slate-700">Services</legend>
          {services.length === 0 ? (
            <p className="text-sm text-slate-500">
              No services yet.{' '}
              <Link to="/services" className="font-medium text-indigo-700">
                Add services
              </Link>
            </p>
          ) : (
            <div className="space-y-2">
              {services.map((sv) => (
                <Checkbox
                  key={sv.id}
                  label={sv.name}
                  description={sv.active ? undefined : 'Hidden'}
                  checked={serviceIds.includes(sv.id)}
                  onChange={(e) => setServiceIds((ids) => (e.target.checked ? [...ids, sv.id] : ids.filter((x) => x !== sv.id)))}
                />
              ))}
            </div>
          )}
        </fieldset>
        <div className="flex justify-end">
          <Button type="submit" variant="primary" loading={busy}>
            Save profile
          </Button>
        </div>
      </form>
    </Card>
  )
}

// ---- working hours -----------------------------------------------------------

type Interval = { start: string; end: string }
type Week = Record<DayOfWeek, Interval[]>

function toWeek(entries: WorkingHoursEntry[]): Week {
  const week = Object.fromEntries(DAYS.map((d) => [d, [] as Interval[]])) as Week
  for (const e of entries) week[e.dayOfWeek].push({ start: e.start.slice(0, 5), end: e.end.slice(0, 5) })
  for (const d of DAYS) week[d].sort((a, b) => a.start.localeCompare(b.start))
  return week
}

/** End "00:00" means midnight. */
function endMinutes(hm: string): number {
  const m = parseHm(hm)
  return m === 0 ? 1440 : m
}

function validate(week: Week): string | null {
  for (const d of DAYS) {
    const list = [...week[d]].sort((a, b) => a.start.localeCompare(b.start))
    for (let i = 0; i < list.length; i++) {
      const { start, end } = list[i]
      if (!start || !end) return `${dayLabel(d)}: fill in both times`
      if (parseHm(start) >= endMinutes(end)) return `${dayLabel(d)}: ${start} - ${end} ends before it starts`
      if (i > 0 && parseHm(start) < endMinutes(list[i - 1].end)) return `${dayLabel(d)}: intervals overlap`
    }
  }
  return null
}

function WorkingHoursEditor({ staff, onSaved }: { staff: Staff; onSaved: (s: Staff) => void }) {
  const { business } = useBusiness()
  const toast = useToast()
  const [week, setWeek] = useState<Week>(() => toWeek(staff.workingHours))
  const [dirty, setDirty] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    if (!dirty) setWeek(toWeek(staff.workingHours))
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [staff.workingHours])

  const change = (fn: (w: Week) => Week) => {
    setWeek((w) => fn(w))
    setDirty(true)
    setError(null)
  }

  const setIv = (day: DayOfWeek, i: number, patch: Partial<Interval>) =>
    change((w) => ({ ...w, [day]: w[day].map((iv, j) => (j === i ? { ...iv, ...patch } : iv)) }))

  const addInterval = (day: DayOfWeek) =>
    change((w) => {
      const last = w[day][w[day].length - 1]
      const next = last ? { start: last.end === '00:00' ? '' : last.end, end: '' } : { start: '09:00', end: '18:00' }
      return { ...w, [day]: [...w[day], next] }
    })

  const removeInterval = (day: DayOfWeek, i: number) => change((w) => ({ ...w, [day]: w[day].filter((_, j) => j !== i) }))

  const copyMonday = () =>
    change((w) => {
      const next = { ...w }
      for (const d of ['TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY'] as DayOfWeek[]) next[d] = w.MONDAY.map((iv) => ({ ...iv }))
      return next
    })

  const save = async () => {
    const problem = validate(week)
    if (problem) {
      setError(problem)
      return
    }
    setBusy(true)
    setError(null)
    try {
      const hours: WorkingHoursEntry[] = DAYS.flatMap((d) => week[d].map((iv) => ({ dayOfWeek: d, start: iv.start, end: iv.end })))
      onSaved(await staffApi.workingHours(business.id, staff.id, hours))
      setDirty(false)
      toast('Working hours saved')
    } catch (e) {
      setError(errorMessage(e))
    } finally {
      setBusy(false)
    }
  }

  return (
    <Card>
      <CardHeader
        title="Weekly working hours"
        actions={
          <Button variant="ghost" onClick={copyMonday} disabled={week.MONDAY.length === 0}>
            Copy Monday to Tue-Fri
          </Button>
        }
      />
      <div className="p-4">
        <p className="mb-4 text-xs text-slate-500">
          Local time, {timeZoneLabel(business.timezone)}. Add a second interval for breaks, for example 09:00-12:00 and
          13:00-18:00. An end of 00:00 means midnight.
        </p>
        {error && (
          <div className="mb-4">
            <Alert>{error}</Alert>
          </div>
        )}
        <div className="divide-y divide-slate-100">
          {DAYS.map((day) => (
            <div key={day} className="flex flex-col gap-2 py-3 sm:flex-row sm:items-start">
              <div className="flex w-32 shrink-0 items-center gap-2 pt-1.5">
                <span className={`h-2 w-2 rounded-full ${week[day].length ? 'bg-indigo-500' : 'bg-slate-300'}`} aria-hidden="true" />
                <span className="text-sm font-medium text-slate-800">{dayLabel(day)}</span>
              </div>
              <div className="flex-1 space-y-2">
                {week[day].length === 0 && <p className="pt-1.5 text-sm text-slate-400">Closed</p>}
                {week[day].map((iv, i) => (
                  <div key={i} className="flex items-center gap-2">
                    <Input
                      type="time"
                      step={300}
                      aria-label={`${dayLabel(day)} interval ${i + 1} start`}
                      value={iv.start}
                      onChange={(e) => setIv(day, i, { start: e.target.value })}
                      className="w-32"
                    />
                    <span className="text-slate-400">-</span>
                    <Input
                      type="time"
                      step={300}
                      aria-label={`${dayLabel(day)} interval ${i + 1} end`}
                      value={iv.end}
                      onChange={(e) => setIv(day, i, { end: e.target.value })}
                      className="w-32"
                    />
                    <IconButton label="Remove interval" onClick={() => removeInterval(day, i)}>
                      <Icon d={icons.close} className="h-4 w-4" />
                    </IconButton>
                  </div>
                ))}
              </div>
              <Button variant="ghost" className="self-start" onClick={() => addInterval(day)}>
                <Icon d={icons.plus} className="h-4 w-4" />
                {week[day].length ? 'Add interval' : 'Add hours'}
              </Button>
            </div>
          ))}
        </div>
        <div className="mt-4 flex items-center justify-end gap-3">
          {dirty && <span className="text-xs text-amber-700">Unsaved changes</span>}
          <Button variant="primary" onClick={save} loading={busy} disabled={!dirty}>
            Save hours
          </Button>
        </div>
      </div>
    </Card>
  )
}

// ---- time off ---------------------------------------------------------------

function describeTimeOff(t: TimeOff): string {
  const sameDay = t.startDate === t.endDate
  const days = sameDay ? formatDay(t.startDate) : `${formatDay(t.startDate)} - ${formatDay(t.endDate)}`
  if (t.allDay) return days
  const from = t.startTime ? t.startTime.slice(0, 5) : 'start of day'
  const to = t.endTime ? t.endTime.slice(0, 5) : 'end of day'
  return sameDay ? `${days}, ${from} - ${to}` : `${formatDay(t.startDate)} ${from} - ${formatDay(t.endDate)} ${to}`
}

function TimeOffCard({ staff }: { staff: Staff }) {
  const { business } = useBusiness()
  const toast = useToast()
  const list = useAsync(() => staffApi.timeOff(business.id, staff.id), [business.id, staff.id])
  const [adding, setAdding] = useState(false)
  const today = todayIn(business.timezone)
  const items = [...(list.data ?? [])].sort((a, b) => a.startDate.localeCompare(b.startDate))
  const upcoming = items.filter((t) => t.endDate >= today)
  const past = items.filter((t) => t.endDate < today)

  const remove = async (t: TimeOff) => {
    try {
      await staffApi.deleteTimeOff(business.id, staff.id, t.id)
      list.setData((l) => l?.filter((x) => x.id !== t.id))
      toast('Time off removed')
    } catch (e) {
      toast(errorMessage(e), 'error')
    }
  }

  const row = (t: TimeOff, muted = false) => (
    <li key={t.id} className="flex items-center justify-between gap-3 px-4 py-3">
      <div className={muted ? 'text-slate-400' : ''}>
        <p className="text-sm font-medium text-slate-800">{describeTimeOff(t)}</p>
        <p className="text-xs text-slate-500">{t.reason || (t.allDay ? 'All day' : 'Part of the day')}</p>
      </div>
      <IconButton label="Delete time off" onClick={() => void remove(t)}>
        <Icon d={icons.trash} className="h-4 w-4" />
      </IconButton>
    </li>
  )

  return (
    <Card>
      <CardHeader
        title="Time off"
        actions={
          <Button onClick={() => setAdding(true)}>
            <Icon d={icons.plus} className="h-4 w-4" /> Add time off
          </Button>
        }
      />
      {list.error && (
        <div className="p-4">
          <Alert>{list.error}</Alert>
        </div>
      )}
      {list.loading ? (
        <Loading />
      ) : items.length === 0 ? (
        <EmptyState title="No time off planned">Holidays, sick days or a dentist appointment: blocked times are not offered to customers.</EmptyState>
      ) : (
        <ul className="divide-y divide-slate-100">
          {upcoming.map((t) => row(t))}
          {past.length > 0 && (
            <li className="bg-slate-50 px-4 py-1.5 text-xs font-semibold uppercase tracking-wide text-slate-500">Past</li>
          )}
          {past.slice(-5).map((t) => row(t, true))}
        </ul>
      )}
      {adding && (
        <TimeOffModal
          staff={staff}
          onClose={() => setAdding(false)}
          onAdded={(t) => {
            list.setData((l) => [...(l ?? []), t])
            setAdding(false)
            toast('Time off added')
          }}
        />
      )}
    </Card>
  )
}

function TimeOffModal({ staff, onClose, onAdded }: { staff: Staff; onClose: () => void; onAdded: (t: TimeOff) => void }) {
  const { business } = useBusiness()
  const today = todayIn(business.timezone)
  const [startDate, setStartDate] = useState(today)
  const [endDate, setEndDate] = useState(today)
  const [allDay, setAllDay] = useState(true)
  const [startTime, setStartTime] = useState('12:00')
  const [endTime, setEndTime] = useState('14:00')
  const [reason, setReason] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [busy, setBusy] = useState(false)

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    if (endDate < startDate) {
      setError('The end date is before the start date')
      return
    }
    setBusy(true)
    setError(null)
    setFieldErrors({})
    try {
      onAdded(
        await staffApi.addTimeOff(business.id, staff.id, {
          startDate,
          endDate,
          startTime: allDay ? undefined : startTime || undefined,
          endTime: allDay ? undefined : endTime || undefined,
          reason: reason.trim() || undefined,
        }),
      )
    } catch (err) {
      setError(errorMessage(err))
      if (err instanceof ApiError) setFieldErrors(err.fieldErrors)
      setBusy(false)
    }
  }

  return (
    <Modal title={`Time off for ${staff.name}`} onClose={onClose}>
      <form onSubmit={submit} noValidate>
        <div className="space-y-4 p-5">
          {error && <Alert>{error}</Alert>}
          <div className="grid grid-cols-2 gap-4">
            <Field label="From" htmlFor="to-start" error={fieldErrors.startDate}>
              <Input
                id="to-start"
                type="date"
                value={startDate}
                onChange={(e) => {
                  setStartDate(e.target.value)
                  if (endDate < e.target.value) setEndDate(e.target.value)
                }}
              />
            </Field>
            <Field label="Until" htmlFor="to-end" error={fieldErrors.endDate}>
              <Input id="to-end" type="date" min={startDate} value={endDate} onChange={(e) => setEndDate(e.target.value)} />
            </Field>
          </div>
          <Checkbox label="All day" checked={allDay} onChange={(e) => setAllDay(e.target.checked)} />
          {!allDay && (
            <div className="grid grid-cols-2 gap-4">
              <Field label={startDate === endDate ? 'From time' : `Starting at (${formatDay(startDate)})`} htmlFor="to-st" error={fieldErrors.startTime}>
                <Input id="to-st" type="time" step={300} value={startTime} onChange={(e) => setStartTime(e.target.value)} />
              </Field>
              <Field label={startDate === endDate ? 'Until time' : `Ending at (${formatDay(endDate)})`} htmlFor="to-et" error={fieldErrors.endTime}>
                <Input id="to-et" type="time" step={300} value={endTime} onChange={(e) => setEndTime(e.target.value)} />
              </Field>
            </div>
          )}
          <Field label="Reason" htmlFor="to-reason" error={fieldErrors.reason} hint="Optional, only visible to your team.">
            <Input id="to-reason" maxLength={200} value={reason} placeholder="Holiday" onChange={(e) => setReason(e.target.value)} />
          </Field>
        </div>
        <div className="flex justify-end gap-2 border-t border-slate-200 px-5 py-3">
          <Button onClick={onClose}>Cancel</Button>
          <Button type="submit" variant="primary" loading={busy}>
            Add time off
          </Button>
        </div>
      </form>
    </Modal>
  )
}

// ---- iCal ------------------------------------------------------------------

function IcalCard({ staff, onSaved }: { staff: Staff; onSaved: (s: Staff) => void }) {
  const { business } = useBusiness()
  const toast = useToast()
  const [busy, setBusy] = useState(false)
  const [confirming, setConfirming] = useState(false)

  const rotate = async () => {
    setBusy(true)
    try {
      onSaved(await staffApi.rotateIcalToken(business.id, staff.id))
      toast(staff.icalUrl ? 'New calendar link created; the old one stopped working' : 'Calendar link created')
      setConfirming(false)
    } catch (e) {
      toast(errorMessage(e), 'error')
    } finally {
      setBusy(false)
    }
  }

  return (
    <Card>
      <CardHeader title="Calendar feed" />
      <div className="space-y-3 p-4 text-sm">
        <p className="text-slate-600">
          A private link with {staff.name}'s upcoming appointments. Subscribe in Google Calendar ("Other calendars", "From
          URL"), Apple Calendar ("File", "New Calendar Subscription") or Outlook. It updates automatically.
        </p>
        {staff.icalUrl ? (
          <>
            <div className="flex items-center gap-2 rounded-md bg-slate-50 px-3 py-2 ring-1 ring-inset ring-slate-200">
              <code className="min-w-0 flex-1 truncate font-mono text-xs text-slate-800">{staff.icalUrl}</code>
              <CopyButton text={staff.icalUrl} />
            </div>
            <p className="text-xs text-slate-500">Anyone with this link can see the appointments. If it leaks, create a new one.</p>
            {confirming ? (
              <div className="flex flex-wrap items-center gap-2 rounded-md bg-amber-50 p-3 ring-1 ring-inset ring-amber-200">
                <span className="flex-1 text-xs text-amber-900">Existing subscriptions stop updating. Continue?</span>
                <Button onClick={() => setConfirming(false)}>Cancel</Button>
                <Button variant="danger" loading={busy} onClick={rotate}>
                  Regenerate
                </Button>
              </div>
            ) : (
              <Button onClick={() => setConfirming(true)}>Regenerate link</Button>
            )}
          </>
        ) : (
          <Button variant="primary" loading={busy} onClick={rotate}>
            <Icon d={icons.calendar} className="h-4 w-4" /> Create calendar link
          </Button>
        )}
      </div>
    </Card>
  )
}
