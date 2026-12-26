// Mirrors the Spring Boot DTO records. The API omits null fields (Jackson non_null),
// so every nullable field is optional here.

export interface User {
  id: number
  email: string
  displayName: string
}

export interface TokenResponse {
  accessToken: string
  refreshToken: string
  expiresIn: number
  user: User
}

// ---- business ------------------------------------------------------------

export interface BookingRules {
  slotStepMinutes: number
  minNoticeMinutes: number
  maxDaysAhead: number
  cancellationCutoffHours: number
}

export interface Business extends BookingRules {
  id: number
  name: string
  slug: string
  timezone: string
  phone?: string
  address?: string
  bookingUrl: string
  createdAt: string
}

export interface BusinessRequest {
  name: string
  slug: string
  timezone: string
  phone?: string
  address?: string
  slotStepMinutes?: number
  minNoticeMinutes?: number
  maxDaysAhead?: number
  cancellationCutoffHours?: number
}

// ---- catalog -------------------------------------------------------------

export interface Service {
  id: number
  name: string
  description?: string
  durationMinutes: number
  bufferAfterMinutes: number
  /** BigDecimal, serialized as a JSON number. */
  price: number
  currency: string
  active: boolean
  staffIds: number[]
}

export interface ServiceRequest {
  name: string
  description?: string
  durationMinutes: number
  bufferAfterMinutes?: number
  price: number
  currency?: string
  active?: boolean
  staffIds?: number[]
}

// ---- staff ---------------------------------------------------------------

export type DayOfWeek = 'MONDAY' | 'TUESDAY' | 'WEDNESDAY' | 'THURSDAY' | 'FRIDAY' | 'SATURDAY' | 'SUNDAY'

export const DAYS: DayOfWeek[] = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY']

/** Times are "HH:mm" in business-local time; an end of "00:00" means midnight. */
export interface WorkingHoursEntry {
  dayOfWeek: DayOfWeek
  start: string
  end: string
}

export interface Staff {
  id: number
  name: string
  email?: string
  active: boolean
  /** Absent until a token has been generated. */
  icalUrl?: string
  serviceIds: number[]
  workingHours: WorkingHoursEntry[]
}

export interface StaffRequest {
  name: string
  email?: string
  active?: boolean
  serviceIds?: number[]
}

export interface TimeOff {
  id: number
  startDate: string
  endDate: string
  startTime?: string
  endTime?: string
  allDay: boolean
  reason?: string
}

export interface TimeOffRequest {
  startDate: string
  endDate: string
  startTime?: string
  endTime?: string
  reason?: string
}

// ---- availability --------------------------------------------------------

export interface SlotView {
  startsAt: string
  endsAt: string
  /** "HH:mm" in the business time zone. */
  localTime: string
  staffIds: number[]
}

export interface DaySlots {
  date: string
  timezone: string
  serviceId: number
  slots: SlotView[]
}

// ---- booking -------------------------------------------------------------

export type AppointmentStatus = 'CONFIRMED' | 'COMPLETED' | 'NO_SHOW' | 'CANCELLED'
export type AppointmentSource = 'ONLINE' | 'ADMIN'

export interface Ref {
  id: number
  name?: string
}

export interface CustomerInfo {
  name: string
  phone?: string
  email?: string
}

export interface BookingRequest {
  serviceId: number
  staffId?: number
  startsAt: string
  customer: CustomerInfo
  note?: string
}

export interface BookingResponse {
  id: number
  status: AppointmentStatus
  startsAt: string
  endsAt: string
  timezone: string
  service: Ref
  staff: Ref
  customerName: string
  price: number
  currency: string
  manageToken: string
  manageUrl: string
}

export interface BusinessSummary {
  name: string
  slug: string
  phone?: string
  address?: string
}

export interface ManageView {
  id: number
  status: AppointmentStatus
  startsAt: string
  endsAt: string
  timezone: string
  business: BusinessSummary
  service: Ref
  staff: Ref
  customerName: string
  note?: string
  price: number
  currency: string
  canChange: boolean
  changeDeadline: string
}

export interface PublicService {
  id: number
  name: string
  description?: string
  durationMinutes: number
  price: number
  currency: string
  staffIds: number[]
}

export interface PublicBusiness {
  name: string
  slug: string
  timezone: string
  phone?: string
  address?: string
  rules: BookingRules
  services: PublicService[]
  staff: Ref[]
}

export interface AdminBookingRequest {
  serviceId: number
  staffId: number
  startsAt: string
  customer: CustomerInfo
  note?: string
  internalNote?: string
}

export interface Appointment {
  id: number
  status: AppointmentStatus
  source: AppointmentSource
  startsAt: string
  endsAt: string
  blockedUntil: string
  service: Ref
  staff: Ref
  customer: CustomerInfo
  note?: string
  internalNote?: string
  price: number
  currency: string
  createdAt: string
  cancelledAt?: string
}

// ---- stats ---------------------------------------------------------------

export interface Money {
  currency: string
  amount: number
}

export interface StaffUtilization {
  staffId: number
  name: string
  bookedMinutes: number
  workingMinutes: number
  utilizationPercent: number
}

export interface DashboardStats {
  from: string
  to: string
  timezone: string
  bookings: number
  confirmed: number
  completed: number
  noShows: number
  cancellations: number
  /** Fraction, 0.25 = 25%. */
  noShowRate: number
  cancellationRate: number
  estimatedRevenue: Money[]
  busiestWeekday?: DayOfWeek
  busiestHour?: number
  bookingsByWeekday: Partial<Record<DayOfWeek, number>>
  bookingsByHour: number[]
  staff: StaffUtilization[]
}
