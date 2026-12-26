import type { AppointmentStatus } from '../api/types'
import { Badge } from './ui'

export const STATUS_LABEL: Record<AppointmentStatus, string> = {
  CONFIRMED: 'Confirmed',
  COMPLETED: 'Completed',
  NO_SHOW: 'No-show',
  CANCELLED: 'Cancelled',
}

const TONE = {
  CONFIRMED: 'indigo',
  COMPLETED: 'green',
  NO_SHOW: 'amber',
  CANCELLED: 'gray',
} as const

/** Classes for calendar blocks per status. */
export const STATUS_BLOCK: Record<AppointmentStatus, string> = {
  CONFIRMED: 'border-indigo-500 bg-indigo-50 text-indigo-950 hover:bg-indigo-100',
  COMPLETED: 'border-emerald-500 bg-emerald-50 text-emerald-950 hover:bg-emerald-100',
  NO_SHOW: 'border-amber-500 bg-amber-50 text-amber-950 hover:bg-amber-100',
  CANCELLED: 'border-slate-300 bg-slate-50 text-slate-500 line-through decoration-slate-400 hover:bg-slate-100',
}

export function StatusBadge({ status }: { status: AppointmentStatus }) {
  return <Badge tone={TONE[status]}>{STATUS_LABEL[status]}</Badge>
}
