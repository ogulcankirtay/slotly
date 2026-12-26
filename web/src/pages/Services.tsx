import { useState, type FormEvent } from 'react'
import { ApiError, errorMessage } from '../api/client'
import { servicesApi, staffApi } from '../api/endpoints'
import type { Service, Staff } from '../api/types'
import { Modal } from '../components/Modal'
import { useToast } from '../components/Toast'
import {
  Alert,
  Badge,
  Button,
  Card,
  Checkbox,
  EmptyState,
  Field,
  Icon,
  icons,
  Input,
  Loading,
  PageHeader,
  Table,
  Td,
  Textarea,
  Th,
} from '../components/ui'
import { useBusiness } from '../lib/business'
import { formatMinutes, formatMoney } from '../lib/format'
import { useAsync, useDocumentTitle } from '../lib/hooks'

export function Services() {
  useDocumentTitle('Services')
  const { business } = useBusiness()
  const toast = useToast()
  const services = useAsync(() => servicesApi.list(business.id), [business.id])
  const staff = useAsync(() => staffApi.list(business.id), [business.id])
  const [editing, setEditing] = useState<Service | 'new' | null>(null)
  const [deleting, setDeleting] = useState<Service | null>(null)

  const staffName = (id: number) => staff.data?.find((s) => s.id === id)?.name ?? `#${id}`

  return (
    <div>
      <PageHeader
        title="Services"
        subtitle="What customers can book, how long it takes and what it costs."
        actions={
          <Button variant="primary" onClick={() => setEditing('new')}>
            <Icon d={icons.plus} className="h-4 w-4" /> New service
          </Button>
        }
      />
      {services.error && <Alert>{services.error}</Alert>}
      <Card>
        {services.loading ? (
          <Loading />
        ) : !services.data?.length ? (
          <EmptyState
            title="No services yet"
            action={
              <Button variant="primary" onClick={() => setEditing('new')}>
                Add your first service
              </Button>
            }
          >
            Add the treatments or sessions you offer, for example "Haircut, 45 min". Then choose which staff members perform
            each one.
          </EmptyState>
        ) : (
          <Table>
            <thead className="bg-slate-50">
              <tr>
                <Th>Service</Th>
                <Th>Duration</Th>
                <Th>Price</Th>
                <Th>Staff</Th>
                <Th>Status</Th>
                <Th className="text-right">
                  <span className="sr-only">Actions</span>
                </Th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {services.data.map((s) => (
                <tr key={s.id} className="hover:bg-slate-50">
                  <Td>
                    <button type="button" onClick={() => setEditing(s)} className="text-left font-medium text-slate-900 hover:text-indigo-700">
                      {s.name}
                    </button>
                    {s.description && <p className="max-w-xs truncate text-xs text-slate-500">{s.description}</p>}
                  </Td>
                  <Td className="whitespace-nowrap">
                    {formatMinutes(s.durationMinutes)}
                    {s.bufferAfterMinutes > 0 && <span className="text-xs text-slate-500"> + {s.bufferAfterMinutes} min buffer</span>}
                  </Td>
                  <Td className="whitespace-nowrap tabular-nums">{formatMoney(s.price, s.currency)}</Td>
                  <Td>
                    {s.staffIds.length ? (
                      <span className="text-sm">{s.staffIds.map(staffName).join(', ')}</span>
                    ) : (
                      <Badge tone="amber">No staff</Badge>
                    )}
                  </Td>
                  <Td>{s.active ? <Badge tone="green">Active</Badge> : <Badge>Hidden</Badge>}</Td>
                  <Td className="whitespace-nowrap text-right">
                    <Button variant="ghost" onClick={() => setEditing(s)}>
                      Edit
                    </Button>
                    <Button variant="ghost" className="text-red-700 hover:text-red-800" onClick={() => setDeleting(s)}>
                      Delete
                    </Button>
                  </Td>
                </tr>
              ))}
            </tbody>
          </Table>
        )}
      </Card>

      {editing && (
        <ServiceModal
          service={editing === 'new' ? undefined : editing}
          staff={staff.data ?? []}
          onClose={() => setEditing(null)}
          onSaved={(saved) => {
            services.setData((list) => {
              const current = list ?? []
              return current.some((x) => x.id === saved.id) ? current.map((x) => (x.id === saved.id ? saved : x)) : [...current, saved]
            })
            setEditing(null)
            toast(editing === 'new' ? 'Service created' : 'Service saved')
          }}
        />
      )}

      {deleting && (
        <ConfirmDelete
          service={deleting}
          onClose={() => setDeleting(null)}
          onConfirm={async () => {
            await servicesApi.remove(business.id, deleting.id)
            services.setData((list) => list?.filter((x) => x.id !== deleting.id))
            setDeleting(null)
            toast('Service deleted')
          }}
        />
      )}
    </div>
  )
}

function ConfirmDelete({ service, onClose, onConfirm }: { service: Service; onClose: () => void; onConfirm: () => Promise<void> }) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  return (
    <Modal title="Delete service" onClose={onClose}>
      <div className="space-y-3 p-5 text-sm text-slate-600">
        {error && <Alert>{error}</Alert>}
        <p>
          Delete <span className="font-semibold text-slate-900">{service.name}</span>? It disappears from the booking page.
          If it has appointments, consider hiding it instead (untick "Bookable online").
        </p>
      </div>
      <div className="flex justify-end gap-2 border-t border-slate-200 px-5 py-3">
        <Button onClick={onClose}>Keep it</Button>
        <Button
          variant="danger"
          loading={busy}
          onClick={async () => {
            setBusy(true)
            setError(null)
            try {
              await onConfirm()
            } catch (e) {
              setError(errorMessage(e))
              setBusy(false)
            }
          }}
        >
          Delete
        </Button>
      </div>
    </Modal>
  )
}

function ServiceModal({
  service,
  staff,
  onClose,
  onSaved,
}: {
  service?: Service
  staff: Staff[]
  onClose: () => void
  onSaved: (s: Service) => void
}) {
  const { business } = useBusiness()
  const [name, setName] = useState(service?.name ?? '')
  const [description, setDescription] = useState(service?.description ?? '')
  const [duration, setDuration] = useState(String(service?.durationMinutes ?? 30))
  const [buffer, setBuffer] = useState(String(service?.bufferAfterMinutes ?? 0))
  const [price, setPrice] = useState(service ? String(service.price) : '')
  const [currency, setCurrency] = useState(service?.currency ?? 'TRY')
  const [active, setActive] = useState(service?.active ?? true)
  const [staffIds, setStaffIds] = useState<number[]>(service?.staffIds ?? staff.filter((s) => s.active).map((s) => s.id))
  const [error, setError] = useState<string | null>(null)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [busy, setBusy] = useState(false)

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    setBusy(true)
    setError(null)
    setFieldErrors({})
    const body = {
      name: name.trim(),
      description: description.trim() || undefined,
      durationMinutes: Number(duration),
      bufferAfterMinutes: Number(buffer || 0),
      price: Number(price.replace(',', '.') || 0),
      currency: currency.trim().toUpperCase(),
      active,
      staffIds,
    }
    try {
      onSaved(service ? await servicesApi.update(business.id, service.id, body) : await servicesApi.create(business.id, body))
    } catch (err) {
      setError(errorMessage(err))
      if (err instanceof ApiError) setFieldErrors(err.fieldErrors)
    } finally {
      setBusy(false)
    }
  }

  return (
    <Modal title={service ? 'Edit service' : 'New service'} onClose={onClose}>
      <form onSubmit={submit} noValidate>
        <div className="space-y-4 p-5">
          {error && <Alert>{error}</Alert>}
          <Field label="Name" htmlFor="s-name" error={fieldErrors.name}>
            <Input id="s-name" required maxLength={120} value={name} onChange={(e) => setName(e.target.value)} invalid={!!fieldErrors.name} />
          </Field>
          <Field label="Description" htmlFor="s-desc" error={fieldErrors.description} hint="Shown to customers on the booking page.">
            <Textarea id="s-desc" maxLength={1000} rows={2} value={description} onChange={(e) => setDescription(e.target.value)} />
          </Field>
          <div className="grid grid-cols-2 gap-4">
            <Field label="Duration (minutes)" htmlFor="s-dur" error={fieldErrors.durationMinutes}>
              <Input id="s-dur" type="number" min={5} max={720} step={5} value={duration} onChange={(e) => setDuration(e.target.value)} invalid={!!fieldErrors.durationMinutes} />
            </Field>
            <Field label="Buffer after (minutes)" htmlFor="s-buf" error={fieldErrors.bufferAfterMinutes} hint="Clean-up time, not shown to customers.">
              <Input id="s-buf" type="number" min={0} max={240} step={5} value={buffer} onChange={(e) => setBuffer(e.target.value)} />
            </Field>
            <Field label="Price" htmlFor="s-price" error={fieldErrors.price}>
              <Input id="s-price" inputMode="decimal" value={price} placeholder="0" onChange={(e) => setPrice(e.target.value)} invalid={!!fieldErrors.price} />
            </Field>
            <Field label="Currency" htmlFor="s-cur" error={fieldErrors.currency}>
              <Input id="s-cur" maxLength={3} value={currency} onChange={(e) => setCurrency(e.target.value.toUpperCase())} invalid={!!fieldErrors.currency} />
            </Field>
          </div>
          <Checkbox label="Bookable online" description="Hidden services stay on existing appointments but cannot be booked." checked={active} onChange={(e) => setActive(e.target.checked)} />
          <fieldset>
            <legend className="mb-2 text-sm font-medium text-slate-700">Performed by</legend>
            {staff.length === 0 ? (
              <p className="text-sm text-slate-500">No staff yet. Add staff members on the Staff page, then assign them here.</p>
            ) : (
              <div className="grid gap-2 sm:grid-cols-2">
                {staff.map((s) => (
                  <Checkbox
                    key={s.id}
                    label={s.name}
                    description={s.active ? undefined : 'Inactive'}
                    checked={staffIds.includes(s.id)}
                    onChange={(e) => setStaffIds((ids) => (e.target.checked ? [...ids, s.id] : ids.filter((x) => x !== s.id)))}
                  />
                ))}
              </div>
            )}
          </fieldset>
        </div>
        <div className="flex justify-end gap-2 border-t border-slate-200 px-5 py-3">
          <Button onClick={onClose}>Cancel</Button>
          <Button type="submit" variant="primary" loading={busy}>
            {service ? 'Save' : 'Create service'}
          </Button>
        </div>
      </form>
    </Modal>
  )
}
