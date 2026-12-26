import { useState } from 'react'
import { appointmentsApi, staffApi } from '../api/endpoints'
import type { Appointment, AppointmentStatus } from '../api/types'
import { AppointmentPanel } from '../components/AppointmentPanel'
import { STATUS_LABEL, StatusBadge } from '../components/status'
import { Alert, Badge, Card, EmptyState, Field, Input, Loading, PageHeader, Select, Table, Td, Th } from '../components/ui'
import { useBusiness } from '../lib/business'
import { addDays, daysBetween, formatDate, formatMoney, formatTimeRange, timeZoneLabel, todayIn } from '../lib/format'
import { useAsync, useDocumentTitle } from '../lib/hooks'

const MAX_RANGE = 93

export function Appointments() {
  useDocumentTitle('Appointments')
  const { business } = useBusiness()
  const tz = business.timezone
  const today = todayIn(tz)
  const [from, setFrom] = useState(today)
  const [to, setTo] = useState(addDays(today, 13))
  const [staffId, setStaffId] = useState<number | undefined>()
  const [status, setStatus] = useState<AppointmentStatus | ''>('')
  const [search, setSearch] = useState('')
  const [selectedId, setSelectedId] = useState<number | null>(null)

  const rangeError =
    to < from ? 'The end date is before the start date' : daysBetween(from, to) > MAX_RANGE ? `Choose at most ${MAX_RANGE} days` : null

  const staff = useAsync(() => staffApi.list(business.id), [business.id])
  const list = useAsync(
    async () => (rangeError ? undefined : appointmentsApi.list(business.id, from, to, staffId)),
    [business.id, from, to, staffId, rangeError],
  )

  const q = search.trim().toLowerCase()
  const rows = (list.data ?? [])
    .filter((a) => !status || a.status === status)
    .filter(
      (a) =>
        !q ||
        a.customer.name.toLowerCase().includes(q) ||
        (a.customer.phone ?? '').replace(/\s/g, '').includes(q.replace(/\s/g, '')) ||
        (a.customer.email ?? '').toLowerCase().includes(q),
    )
    .sort((x, y) => x.startsAt.localeCompare(y.startsAt))

  const selected = list.data?.find((a) => a.id === selectedId) ?? null
  const replace = (a: Appointment) => list.setData((l) => l?.map((x) => (x.id === a.id ? a : x)))

  return (
    <div>
      <PageHeader title="Appointments" subtitle={`All times in ${timeZoneLabel(tz)}`} />

      <Card className="mb-4 p-4">
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-5">
          <Field label="From" htmlFor="f-from">
            <Input id="f-from" type="date" value={from} onChange={(e) => e.target.value && setFrom(e.target.value)} />
          </Field>
          <Field label="To" htmlFor="f-to">
            <Input id="f-to" type="date" value={to} min={from} onChange={(e) => e.target.value && setTo(e.target.value)} />
          </Field>
          <Field label="Staff" htmlFor="f-staff">
            <Select id="f-staff" value={staffId ?? ''} onChange={(e) => setStaffId(e.target.value ? Number(e.target.value) : undefined)}>
              <option value="">Everyone</option>
              {staff.data?.map((s) => (
                <option key={s.id} value={s.id}>
                  {s.name}
                </option>
              ))}
            </Select>
          </Field>
          <Field label="Status" htmlFor="f-status">
            <Select id="f-status" value={status} onChange={(e) => setStatus(e.target.value as AppointmentStatus | '')}>
              <option value="">Any status</option>
              {(Object.keys(STATUS_LABEL) as AppointmentStatus[]).map((s) => (
                <option key={s} value={s}>
                  {STATUS_LABEL[s]}
                </option>
              ))}
            </Select>
          </Field>
          <Field label="Customer" htmlFor="f-search">
            <Input id="f-search" type="search" placeholder="Name, phone or e-mail" value={search} onChange={(e) => setSearch(e.target.value)} />
          </Field>
        </div>
        <div className="mt-3 flex flex-wrap gap-2 text-xs">
          {[
            { label: 'Today', f: today, t: today },
            { label: 'Next 7 days', f: today, t: addDays(today, 6) },
            { label: 'Next 30 days', f: today, t: addDays(today, 29) },
            { label: 'Last 30 days', f: addDays(today, -29), t: today },
          ].map((p) => (
            <button
              key={p.label}
              type="button"
              onClick={() => {
                setFrom(p.f)
                setTo(p.t)
              }}
              className={`rounded-full px-3 py-1 font-medium ring-1 ring-inset ${
                from === p.f && to === p.t ? 'bg-indigo-50 text-indigo-700 ring-indigo-200' : 'text-slate-600 ring-slate-200 hover:bg-slate-50'
              }`}
            >
              {p.label}
            </button>
          ))}
        </div>
      </Card>

      {(rangeError || list.error) && (
        <div className="mb-4">
          <Alert>{rangeError ?? list.error}</Alert>
        </div>
      )}

      <Card>
        {list.loading && !list.data ? (
          <Loading />
        ) : rows.length === 0 ? (
          <EmptyState title="No appointments">Nothing matches these filters.</EmptyState>
        ) : (
          <>
            <Table>
              <thead className="bg-slate-50">
                <tr>
                  <Th>When</Th>
                  <Th>Customer</Th>
                  <Th>Service</Th>
                  <Th>Staff</Th>
                  <Th>Price</Th>
                  <Th>Status</Th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {rows.map((a) => (
                  <tr key={a.id} onClick={() => setSelectedId(a.id)} className="cursor-pointer hover:bg-slate-50">
                    <Td className="whitespace-nowrap">
                      <button type="button" className="text-left" onClick={() => setSelectedId(a.id)}>
                        <span className="block font-medium text-slate-900">{formatDate(a.startsAt, tz)}</span>
                        <span className="block text-xs tabular-nums text-slate-500">{formatTimeRange(a.startsAt, a.endsAt, tz)}</span>
                      </button>
                    </Td>
                    <Td>
                      <span className="block font-medium text-slate-900">{a.customer.name}</span>
                      <span className="block text-xs text-slate-500">{a.customer.phone ?? a.customer.email}</span>
                    </Td>
                    <Td>
                      {a.service.name}
                      {a.source === 'ADMIN' && (
                        <Badge className="ml-2" tone="gray">
                          Staff
                        </Badge>
                      )}
                    </Td>
                    <Td>{a.staff.name}</Td>
                    <Td className="whitespace-nowrap tabular-nums">{formatMoney(a.price, a.currency)}</Td>
                    <Td>
                      <StatusBadge status={a.status} />
                    </Td>
                  </tr>
                ))}
              </tbody>
            </Table>
            <p className="border-t border-slate-100 px-4 py-2.5 text-xs text-slate-500">
              {rows.length} appointment{rows.length === 1 ? '' : 's'}
            </p>
          </>
        )}
      </Card>

      {selected && <AppointmentPanel appointment={selected} onClose={() => setSelectedId(null)} onChange={replace} />}
    </div>
  )
}
