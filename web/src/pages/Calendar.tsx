import { useEffect, useMemo, useState } from 'react'
import { Link } from 'react-router'
import { appointmentsApi, servicesApi, staffApi } from '../api/endpoints'
import type { Appointment, Staff } from '../api/types'
import { AppointmentPanel } from '../components/AppointmentPanel'
import { NewAppointmentModal } from '../components/NewAppointmentModal'
import { STATUS_BLOCK, STATUS_LABEL, StatusBadge } from '../components/status'
import { useToast } from '../components/Toast'
import { Alert, Button, Card, EmptyState, Icon, IconButton, icons, Loading, PageHeader, Segmented } from '../components/ui'
import { useBusiness } from '../lib/business'
import {
  addDays,
  dayOfWeek,
  formatDay,
  formatHm,
  formatTime,
  localDateOf,
  localMinutes,
  parseHm,
  startOfWeek,
  timeZoneLabel,
  todayIn,
} from '../lib/format'
import { useAsync, useDocumentTitle, useNow } from '../lib/hooks'

const PX_PER_MIN = 1.2
const SLOT_MIN = 15

type View = 'day' | 'week'

export function Calendar() {
  useDocumentTitle('Calendar')
  const { business } = useBusiness()
  const tz = business.timezone
  const toast = useToast()
  const today = todayIn(tz)
  const [date, setDate] = useState(today)
  const [view, setView] = useState<View>('day')
  const [selectedId, setSelectedId] = useState<number | null>(null)
  const [creating, setCreating] = useState<{ staffId?: number; time?: string } | null>(null)

  const from = view === 'day' ? date : startOfWeek(date)
  const to = view === 'day' ? date : addDays(from, 6)

  const staff = useAsync(() => staffApi.list(business.id), [business.id])
  const services = useAsync(() => servicesApi.list(business.id), [business.id])
  const appts = useAsync(() => appointmentsApi.list(business.id, from, to), [business.id, from, to])

  // keep the calendar fresh while it is open on a reception desk
  const reloadAppts = appts.reload
  useEffect(() => {
    const id = window.setInterval(() => void reloadAppts(), 60_000)
    return () => window.clearInterval(id)
  }, [reloadAppts])

  const selected = appts.data?.find((a) => a.id === selectedId) ?? null

  const replace = (a: Appointment) => appts.setData((list) => list?.map((x) => (x.id === a.id ? a : x)))

  const step = view === 'day' ? 1 : 7
  const title =
    view === 'day'
      ? formatDay(date, { weekday: 'long', month: 'long' })
      : `${formatDay(from, { weekday: undefined, year: undefined })} - ${formatDay(to, { weekday: undefined })}`

  return (
    <div>
      <PageHeader
        title="Calendar"
        subtitle={timeZoneLabel(tz)}
        actions={
          <Button variant="primary" onClick={() => setCreating({})}>
            <Icon d={icons.plus} className="h-4 w-4" /> New appointment
          </Button>
        }
      />

      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2">
          <IconButton label={view === 'day' ? 'Previous day' : 'Previous week'} onClick={() => setDate((d) => addDays(d, -step))}>
            <Icon d={icons.chevronLeft} />
          </IconButton>
          <IconButton label={view === 'day' ? 'Next day' : 'Next week'} onClick={() => setDate((d) => addDays(d, step))}>
            <Icon d={icons.chevronRight} />
          </IconButton>
          <Button onClick={() => setDate(today)} disabled={view === 'day' ? date === today : from === startOfWeek(today)}>
            Today
          </Button>
          <input
            type="date"
            aria-label="Go to date"
            value={date}
            onChange={(e) => e.target.value && setDate(e.target.value)}
            className="rounded-md border-0 px-2 py-1.5 text-sm text-slate-700 ring-1 ring-inset ring-slate-300 focus:ring-2 focus:ring-indigo-600 focus:outline-none"
          />
          <h2 className="ml-2 text-base font-semibold text-slate-900">{title}</h2>
        </div>
        <Segmented<View>
          label="Calendar view"
          value={view}
          onChange={setView}
          options={[
            { value: 'day', label: 'Day' },
            { value: 'week', label: 'Week list' },
          ]}
        />
      </div>

      {appts.error && (
        <div className="mb-4">
          <Alert>{appts.error}</Alert>
        </div>
      )}

      {staff.loading || (appts.loading && !appts.data) ? (
        <Card>
          <Loading />
        </Card>
      ) : !staff.data?.length ? (
        <Card>
          <EmptyState title="Add your team to start taking bookings" action={<Link to="/staff" className="text-sm font-medium text-indigo-700 hover:text-indigo-900">Go to Staff</Link>}>
            The calendar shows one column per staff member. Add staff, set their working hours, and create your services.
          </EmptyState>
        </Card>
      ) : view === 'day' ? (
        <DayGrid
          date={date}
          isToday={date === today}
          staff={staff.data}
          appointments={(appts.data ?? []).filter((a) => localDateOf(a.startsAt, tz) === date)}
          onOpen={(a) => setSelectedId(a.id)}
          onEmptyClick={(staffId, time) => setCreating({ staffId, time })}
        />
      ) : (
        <WeekList from={from} today={today} appointments={appts.data ?? []} onOpen={(a) => setSelectedId(a.id)} onDay={(d) => {
          setDate(d)
          setView('day')
        }} />
      )}

      <Legend />

      {selected && <AppointmentPanel appointment={selected} onClose={() => setSelectedId(null)} onChange={replace} />}

      {creating && services.data && staff.data && (
        <NewAppointmentModal
          services={services.data}
          staff={staff.data.filter((s) => s.active)}
          initialDate={date}
          initialStaffId={creating.staffId}
          initialTime={creating.time}
          onClose={() => setCreating(null)}
          onCreated={(a) => {
            setCreating(null)
            toast(`Booked ${a.customer.name} at ${formatTime(a.startsAt, tz)}`)
            const day = localDateOf(a.startsAt, tz)
            if (day >= from && day <= to) appts.setData((list) => [...(list ?? []), a])
          }}
        />
      )}
    </div>
  )
}

function Legend() {
  return (
    <div className="mt-4 flex flex-wrap gap-4 text-xs text-slate-500" aria-hidden="true">
      {(Object.keys(STATUS_LABEL) as (keyof typeof STATUS_LABEL)[]).map((s) => (
        <span key={s} className="inline-flex items-center gap-1.5">
          <span className={`h-3 w-3 rounded-sm border-l-4 ${STATUS_BLOCK[s].split(' ').slice(0, 2).join(' ')}`} />
          {STATUS_LABEL[s]}
        </span>
      ))}
    </div>
  )
}

// ---- day grid ------------------------------------------------------------------

interface Placed {
  a: Appointment
  top: number
  height: number
  lane: number
  lanes: number
}

/** Side-by-side lanes for overlapping blocks (e.g. a cancelled and a new booking at the same time). */
function place(list: Appointment[], tz: string, rangeStart: number, rangeEnd: number): Placed[] {
  const items = list
    .map((a) => {
      const start = Math.max(localMinutes(a.startsAt, tz), rangeStart)
      const rawEnd = localMinutes(a.endsAt, tz)
      const end = Math.min(rawEnd <= start ? 1440 : rawEnd, rangeEnd)
      return { a, start, end: Math.max(end, start + 10) }
    })
    .sort((x, y) => x.start - y.start || (x.a.status === 'CANCELLED' ? 1 : -1))

  const result: Placed[] = []
  let cluster: { item: (typeof items)[number]; lane: number }[] = []
  let clusterEnd = -1
  const flush = () => {
    const lanes = Math.max(1, ...cluster.map((c) => c.lane + 1))
    for (const c of cluster) {
      result.push({
        a: c.item.a,
        top: (c.item.start - rangeStart) * PX_PER_MIN,
        height: Math.max((c.item.end - c.item.start) * PX_PER_MIN - 2, 20),
        lane: c.lane,
        lanes,
      })
    }
    cluster = []
  }
  for (const item of items) {
    if (item.start >= clusterEnd && cluster.length) flush()
    const laneEnds: number[] = []
    for (const c of cluster) laneEnds[c.lane] = Math.max(laneEnds[c.lane] ?? 0, c.item.end)
    let lane = laneEnds.findIndex((e) => e <= item.start)
    if (lane === -1) lane = laneEnds.length
    cluster.push({ item, lane })
    clusterEnd = Math.max(clusterEnd, item.end)
  }
  if (cluster.length) flush()
  return result
}

function DayGrid({
  date,
  isToday,
  staff,
  appointments,
  onOpen,
  onEmptyClick,
}: {
  date: string
  isToday: boolean
  staff: Staff[]
  appointments: Appointment[]
  onOpen: (a: Appointment) => void
  onEmptyClick: (staffId: number, time: string) => void
}) {
  const { business } = useBusiness()
  const tz = business.timezone
  const now = useNow(60_000)
  const weekday = dayOfWeek(date)

  const columns = useMemo(
    () => staff.filter((s) => s.active || appointments.some((a) => a.staff.id === s.id)),
    [staff, appointments],
  )

  const hoursOf = (s: Staff) =>
    s.workingHours
      .filter((h) => h.dayOfWeek === weekday)
      .map((h) => ({ start: parseHm(h.start), end: parseHm(h.end) === 0 ? 1440 : parseHm(h.end) }))

  const [rangeStart, rangeEnd] = useMemo(() => {
    let lo = Infinity
    let hi = -Infinity
    for (const s of columns) for (const h of hoursOf(s)) {
      lo = Math.min(lo, h.start)
      hi = Math.max(hi, h.end)
    }
    for (const a of appointments) {
      const st = localMinutes(a.startsAt, tz)
      const en = localMinutes(a.endsAt, tz)
      lo = Math.min(lo, st)
      hi = Math.max(hi, en <= st ? 1440 : en)
    }
    if (!Number.isFinite(lo)) [lo, hi] = [9 * 60, 18 * 60]
    lo = Math.max(0, Math.floor(lo / 60) * 60)
    hi = Math.min(1440, Math.ceil(hi / 60) * 60)
    if (hi - lo < 4 * 60) hi = Math.min(1440, lo + 4 * 60)
    return [lo, hi]
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [columns, appointments, weekday, tz])

  const height = (rangeEnd - rangeStart) * PX_PER_MIN
  const hours: number[] = []
  for (let m = rangeStart; m < rangeEnd; m += 60) hours.push(m)
  const nowMin = isToday ? localMinutes(new Date(now).toISOString(), tz) : -1

  return (
    <Card className="overflow-hidden">
      <div className="overflow-x-auto">
        <div style={{ minWidth: `${4 + columns.length * 11}rem` }}>
          {/* header */}
          <div className="sticky top-0 z-10 flex border-b border-slate-200 bg-white">
            <div className="w-16 shrink-0" />
            {columns.map((s) => {
              const count = appointments.filter((a) => a.staff.id === s.id && a.status !== 'CANCELLED').length
              const off = hoursOf(s).length === 0
              return (
                <div key={s.id} className="min-w-0 flex-1 border-l border-slate-200 px-3 py-2.5">
                  <p className="truncate text-sm font-semibold text-slate-900">{s.name}</p>
                  <p className="text-xs text-slate-500">
                    {off ? 'Not working' : `${count} appointment${count === 1 ? '' : 's'}`}
                  </p>
                </div>
              )
            })}
          </div>
          {/* body */}
          <div className="relative flex" style={{ height }}>
            <div className="relative w-16 shrink-0">
              {hours.map((m) => (
                <span key={m} className="absolute right-2 -translate-y-1/2 text-xs tabular-nums text-slate-400" style={{ top: (m - rangeStart) * PX_PER_MIN }}>
                  {m === rangeStart ? '' : formatHm(m)}
                </span>
              ))}
            </div>
            {columns.map((s) => {
              const working = hoursOf(s)
              const placed = place(
                appointments.filter((a) => a.staff.id === s.id),
                tz,
                rangeStart,
                rangeEnd,
              )
              return (
                <div key={s.id} className="relative min-w-0 flex-1 border-l border-slate-200 bg-slate-100/70">
                  {working.map((h, i) => (
                    <div
                      key={i}
                      className="absolute inset-x-0 bg-white"
                      style={{
                        top: (Math.max(h.start, rangeStart) - rangeStart) * PX_PER_MIN,
                        height: (Math.min(h.end, rangeEnd) - Math.max(h.start, rangeStart)) * PX_PER_MIN,
                      }}
                    />
                  ))}
                  {/* 15-minute rows: click to book */}
                  {Array.from({ length: (rangeEnd - rangeStart) / SLOT_MIN }, (_, i) => {
                    const m = rangeStart + i * SLOT_MIN
                    const inHours = working.some((h) => m >= h.start && m < h.end)
                    return (
                      <button
                        key={m}
                        type="button"
                        tabIndex={-1}
                        aria-label={`Book ${s.name} at ${formatHm(m)}`}
                        onClick={() => onEmptyClick(s.id, formatHm(m))}
                        disabled={!inHours}
                        className={`absolute inset-x-0 block border-t ${m % 60 === 0 ? 'border-slate-200' : 'border-slate-100'} ${
                          inHours ? 'hover:bg-indigo-50/70' : 'cursor-default'
                        }`}
                        style={{ top: i * SLOT_MIN * PX_PER_MIN, height: SLOT_MIN * PX_PER_MIN }}
                      />
                    )
                  })}
                  {placed.map(({ a, top, height: h, lane, lanes }) => (
                    <button
                      key={a.id}
                      type="button"
                      onClick={() => onOpen(a)}
                      className={`absolute overflow-hidden rounded-md border-l-4 px-2 py-1 text-left shadow-sm ring-1 ring-black/5 transition-colors ${STATUS_BLOCK[a.status]}`}
                      style={{
                        top: top + 1,
                        height: h,
                        left: `calc(${(lane / lanes) * 100}% + 3px)`,
                        width: `calc(${100 / lanes}% - 6px)`,
                        zIndex: a.status === 'CANCELLED' ? 1 : 2,
                      }}
                      title={`${formatTime(a.startsAt, tz)} ${a.customer.name} - ${a.service.name ?? ''} (${STATUS_LABEL[a.status]})`}
                    >
                      <p className="truncate text-xs font-semibold tabular-nums">
                        {formatTime(a.startsAt, tz)} <span className="font-medium">{a.customer.name}</span>
                      </p>
                      {h > 34 && <p className="truncate text-xs opacity-80">{a.service.name}</p>}
                    </button>
                  ))}
                </div>
              )
            })}
            {nowMin >= rangeStart && nowMin <= rangeEnd && (
              <div className="pointer-events-none absolute right-0 left-16 z-20 flex items-center" style={{ top: (nowMin - rangeStart) * PX_PER_MIN }}>
                <span className="-ml-1 h-2 w-2 rounded-full bg-rose-500" />
                <span className="h-px flex-1 bg-rose-500" />
              </div>
            )}
          </div>
        </div>
      </div>
    </Card>
  )
}

// ---- week list -----------------------------------------------------------------

function WeekList({
  from,
  today,
  appointments,
  onOpen,
  onDay,
}: {
  from: string
  today: string
  appointments: Appointment[]
  onOpen: (a: Appointment) => void
  onDay: (day: string) => void
}) {
  const { business } = useBusiness()
  const tz = business.timezone
  const days = Array.from({ length: 7 }, (_, i) => addDays(from, i))
  const byDay = new Map<string, Appointment[]>()
  for (const a of [...appointments].sort((x, y) => x.startsAt.localeCompare(y.startsAt))) {
    const d = localDateOf(a.startsAt, tz)
    byDay.set(d, [...(byDay.get(d) ?? []), a])
  }

  return (
    <div className="space-y-3">
      {days.map((d) => {
        const list = byDay.get(d) ?? []
        const active = list.filter((a) => a.status !== 'CANCELLED').length
        return (
          <Card key={d}>
            <div className="flex items-center justify-between border-b border-slate-100 px-4 py-2.5">
              <button type="button" onClick={() => onDay(d)} className="text-sm font-semibold text-slate-900 hover:text-indigo-700">
                {formatDay(d, { weekday: 'long', year: undefined })}
                {d === today && <span className="ml-2 rounded bg-indigo-600 px-1.5 py-0.5 text-[11px] font-semibold text-white">Today</span>}
              </button>
              <span className="text-xs text-slate-500">{active} booked</span>
            </div>
            {list.length === 0 ? (
              <p className="px-4 py-3 text-sm text-slate-400">No appointments</p>
            ) : (
              <ul className="divide-y divide-slate-100">
                {list.map((a) => (
                  <li key={a.id}>
                    <button type="button" onClick={() => onOpen(a)} className="flex w-full items-center gap-4 px-4 py-2.5 text-left hover:bg-slate-50">
                      <span className="w-24 shrink-0 text-sm font-semibold tabular-nums text-slate-900">
                        {formatTime(a.startsAt, tz)}
                        <span className="font-normal text-slate-400"> - {formatTime(a.endsAt, tz)}</span>
                      </span>
                      <span className="min-w-0 flex-1">
                        <span className={`block truncate text-sm font-medium ${a.status === 'CANCELLED' ? 'text-slate-400 line-through' : 'text-slate-800'}`}>
                          {a.customer.name}
                        </span>
                        <span className="block truncate text-xs text-slate-500">
                          {a.service.name} with {a.staff.name}
                        </span>
                      </span>
                      <StatusBadge status={a.status} />
                    </button>
                  </li>
                ))}
              </ul>
            )}
          </Card>
        )
      })}
    </div>
  )
}
