import { api } from './client'
import type {
  AdminBookingRequest,
  Appointment,
  AppointmentStatus,
  BookingRequest,
  BookingResponse,
  Business,
  BusinessRequest,
  DashboardStats,
  DaySlots,
  ManageView,
  PublicBusiness,
  Service,
  ServiceRequest,
  Staff,
  StaffRequest,
  TimeOff,
  TimeOffRequest,
  WorkingHoursEntry,
} from './types'

const enc = encodeURIComponent

function query(params: Record<string, string | number | undefined>): string {
  const q = new URLSearchParams()
  for (const [k, v] of Object.entries(params)) if (v !== undefined && v !== '') q.set(k, String(v))
  const s = q.toString()
  return s ? `?${s}` : ''
}

// ---- businesses ----------------------------------------------------------

export const businessesApi = {
  list: () => api<Business[]>('/api/businesses'),
  get: (id: number) => api<Business>(`/api/businesses/${id}`),
  create: (body: BusinessRequest) => api<Business>('/api/businesses', { method: 'POST', body }),
  update: (id: number, body: BusinessRequest) => api<Business>(`/api/businesses/${id}`, { method: 'PUT', body }),
}

// ---- services ------------------------------------------------------------

export const servicesApi = {
  list: (b: number) => api<Service[]>(`/api/businesses/${b}/services`),
  create: (b: number, body: ServiceRequest) => api<Service>(`/api/businesses/${b}/services`, { method: 'POST', body }),
  update: (b: number, id: number, body: ServiceRequest) =>
    api<Service>(`/api/businesses/${b}/services/${id}`, { method: 'PUT', body }),
  remove: (b: number, id: number) => api<void>(`/api/businesses/${b}/services/${id}`, { method: 'DELETE' }),
}

// ---- staff ---------------------------------------------------------------

export const staffApi = {
  list: (b: number) => api<Staff[]>(`/api/businesses/${b}/staff`),
  get: (b: number, id: number) => api<Staff>(`/api/businesses/${b}/staff/${id}`),
  create: (b: number, body: StaffRequest) => api<Staff>(`/api/businesses/${b}/staff`, { method: 'POST', body }),
  update: (b: number, id: number, body: StaffRequest) =>
    api<Staff>(`/api/businesses/${b}/staff/${id}`, { method: 'PUT', body }),
  remove: (b: number, id: number) => api<void>(`/api/businesses/${b}/staff/${id}`, { method: 'DELETE' }),
  workingHours: (b: number, id: number, hours: WorkingHoursEntry[]) =>
    api<Staff>(`/api/businesses/${b}/staff/${id}/working-hours`, { method: 'PUT', body: { hours } }),
  rotateIcalToken: (b: number, id: number) =>
    api<Staff>(`/api/businesses/${b}/staff/${id}/ical-token`, { method: 'POST' }),
  timeOff: (b: number, id: number) => api<TimeOff[]>(`/api/businesses/${b}/staff/${id}/time-off`),
  addTimeOff: (b: number, id: number, body: TimeOffRequest) =>
    api<TimeOff>(`/api/businesses/${b}/staff/${id}/time-off`, { method: 'POST', body }),
  deleteTimeOff: (b: number, id: number, timeOffId: number) =>
    api<void>(`/api/businesses/${b}/staff/${id}/time-off/${timeOffId}`, { method: 'DELETE' }),
}

// ---- appointments (admin) ------------------------------------------------

export const appointmentsApi = {
  list: (b: number, from: string, to: string, staffId?: number) =>
    api<Appointment[]>(`/api/businesses/${b}/appointments${query({ from, to, staffId })}`),
  get: (b: number, id: number) => api<Appointment>(`/api/businesses/${b}/appointments/${id}`),
  create: (b: number, body: AdminBookingRequest) =>
    api<Appointment>(`/api/businesses/${b}/appointments`, { method: 'POST', body }),
  setStatus: (b: number, id: number, status: AppointmentStatus) =>
    api<Appointment>(`/api/businesses/${b}/appointments/${id}/status`, { method: 'PATCH', body: { status } }),
  setInternalNote: (b: number, id: number, internalNote: string | undefined) =>
    api<Appointment>(`/api/businesses/${b}/appointments/${id}/internal-note`, {
      method: 'PUT',
      body: { internalNote },
    }),
  availability: (b: number, serviceId: number, date: string, staffId?: number) =>
    api<DaySlots>(`/api/businesses/${b}/availability${query({ serviceId, date, staffId })}`),
}

export const statsApi = {
  get: (b: number, from: string, to: string) =>
    api<DashboardStats>(`/api/businesses/${b}/stats${query({ from, to })}`),
}

// ---- public --------------------------------------------------------------

export const publicApi = {
  business: (slug: string) => api<PublicBusiness>(`/api/public/${enc(slug)}`, { auth: false }),
  availability: (slug: string, serviceId: number, date: string, staffId?: number) =>
    api<DaySlots>(`/api/public/${enc(slug)}/availability${query({ serviceId, date, staffId })}`, { auth: false }),
  book: (slug: string, body: BookingRequest, idempotencyKey: string) =>
    api<BookingResponse>(`/api/public/${enc(slug)}/appointments`, {
      method: 'POST',
      body,
      auth: false,
      headers: { 'Idempotency-Key': idempotencyKey },
    }),
  manage: (token: string) => api<ManageView>(`/api/public/manage/${enc(token)}`, { auth: false }),
  rescheduleAvailability: (token: string, date: string) =>
    api<DaySlots>(`/api/public/manage/${enc(token)}/availability${query({ date })}`, { auth: false }),
  cancel: (token: string) => api<ManageView>(`/api/public/manage/${enc(token)}/cancel`, { method: 'POST', auth: false }),
  reschedule: (token: string, startsAt: string) =>
    api<ManageView>(`/api/public/manage/${enc(token)}/reschedule`, {
      method: 'POST',
      body: { startsAt },
      auth: false,
    }),
}
