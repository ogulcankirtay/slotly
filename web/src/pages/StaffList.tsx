import { useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router'
import { ApiError, errorMessage } from '../api/client'
import { staffApi } from '../api/endpoints'
import { DAYS } from '../api/types'
import { Modal } from '../components/Modal'
import { useToast } from '../components/Toast'
import { Alert, Badge, Button, Card, EmptyState, Field, Icon, icons, Input, Loading, PageHeader } from '../components/ui'
import { useBusiness } from '../lib/business'
import { dayLabel, initials } from '../lib/format'
import { useAsync, useDocumentTitle } from '../lib/hooks'

export function StaffList() {
  useDocumentTitle('Staff')
  const { business } = useBusiness()
  const staff = useAsync(() => staffApi.list(business.id), [business.id])
  const [creating, setCreating] = useState(false)

  return (
    <div>
      <PageHeader
        title="Staff"
        subtitle="Team members, their working hours, time off and calendar feeds."
        actions={
          <Button variant="primary" onClick={() => setCreating(true)}>
            <Icon d={icons.plus} className="h-4 w-4" /> New staff member
          </Button>
        }
      />
      {staff.error && <Alert>{staff.error}</Alert>}
      {staff.loading ? (
        <Card>
          <Loading />
        </Card>
      ) : !staff.data?.length ? (
        <Card>
          <EmptyState
            title="No staff yet"
            action={
              <Button variant="primary" onClick={() => setCreating(true)}>
                Add a staff member
              </Button>
            }
          >
            Add everyone who takes appointments, including yourself. Customers can pick a person or book with anyone.
          </EmptyState>
        </Card>
      ) : (
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
          {staff.data.map((s) => {
            const workDays = DAYS.filter((d) => s.workingHours.some((h) => h.dayOfWeek === d))
            return (
              <Link
                key={s.id}
                to={`/staff/${s.id}`}
                className="group rounded-lg border border-slate-200 bg-white p-4 shadow-sm transition hover:border-indigo-300 hover:shadow-md"
              >
                <div className="flex items-start gap-3">
                  <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full bg-indigo-100 text-sm font-semibold text-indigo-700">
                    {initials(s.name)}
                  </span>
                  <div className="min-w-0 flex-1">
                    <p className="truncate font-medium text-slate-900 group-hover:text-indigo-700">{s.name}</p>
                    <p className="truncate text-xs text-slate-500">{s.email ?? 'No e-mail'}</p>
                  </div>
                  {!s.active && <Badge>Inactive</Badge>}
                </div>
                <div className="mt-4 flex gap-1" aria-label="Working days">
                  {DAYS.map((d) => (
                    <span
                      key={d}
                      title={dayLabel(d)}
                      className={`flex h-7 flex-1 items-center justify-center rounded text-[11px] font-medium ${
                        workDays.includes(d) ? 'bg-indigo-50 text-indigo-700' : 'bg-slate-50 text-slate-400'
                      }`}
                    >
                      {dayLabel(d, true).slice(0, 2)}
                    </span>
                  ))}
                </div>
                <p className="mt-3 text-xs text-slate-500">
                  {s.serviceIds.length} service{s.serviceIds.length === 1 ? '' : 's'}
                  {workDays.length === 0 && <span className="ml-2 font-medium text-amber-700">No working hours set</span>}
                </p>
              </Link>
            )
          })}
        </div>
      )}
      {creating && <NewStaffModal onClose={() => setCreating(false)} />}
    </div>
  )
}

function NewStaffModal({ onClose }: { onClose: () => void }) {
  const { business } = useBusiness()
  const navigate = useNavigate()
  const toast = useToast()
  const [name, setName] = useState('')
  const [email, setEmail] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [busy, setBusy] = useState(false)

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      const created = await staffApi.create(business.id, { name: name.trim(), email: email.trim() || undefined, active: true })
      toast(`${created.name} added. Now set the working hours.`)
      navigate(`/staff/${created.id}`)
    } catch (err) {
      setError(errorMessage(err))
      if (err instanceof ApiError) setFieldErrors(err.fieldErrors)
      setBusy(false)
    }
  }

  return (
    <Modal title="New staff member" onClose={onClose}>
      <form onSubmit={submit} noValidate>
        <div className="space-y-4 p-5">
          {error && <Alert>{error}</Alert>}
          <Field label="Name" htmlFor="st-name" error={fieldErrors.name}>
            <Input id="st-name" required maxLength={120} value={name} onChange={(e) => setName(e.target.value)} invalid={!!fieldErrors.name} />
          </Field>
          <Field label="E-mail" htmlFor="st-email" error={fieldErrors.email} hint="Optional.">
            <Input id="st-email" type="email" value={email} onChange={(e) => setEmail(e.target.value)} invalid={!!fieldErrors.email} />
          </Field>
        </div>
        <div className="flex justify-end gap-2 border-t border-slate-200 px-5 py-3">
          <Button onClick={onClose}>Cancel</Button>
          <Button type="submit" variant="primary" loading={busy}>
            Add staff member
          </Button>
        </div>
      </form>
    </Modal>
  )
}
