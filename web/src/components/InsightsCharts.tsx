import { Bar, BarChart, CartesianGrid, Cell, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { DAYS, type DashboardStats } from '../api/types'
import { dayLabel, formatHour, formatMinutes } from '../lib/format'

// One series per chart: a single sequential hue (indigo), highlight step for the peak.
const BAR = '#818cf8' // indigo-400
const PEAK = '#4f46e5' // indigo-600
const GRID = '#e2e8f0'
const AXIS = '#64748b'

interface TipEntry {
  payload: { label: string; value: number; detail?: string }
}

function Tip({ active, payload, unit }: { active?: boolean; payload?: TipEntry[]; unit: string }) {
  if (!active || !payload?.length) return null
  const p = payload[0].payload
  return (
    <div className="rounded-md bg-slate-900 px-3 py-2 text-xs text-white shadow-lg">
      <div className="font-medium">{p.label}</div>
      <div className="mt-0.5 text-slate-300">
        <span className="font-semibold text-white">{p.value}</span> {unit}
      </div>
      {p.detail && <div className="text-slate-300">{p.detail}</div>}
    </div>
  )
}

export function WeekdayChart({ stats }: { stats: DashboardStats }) {
  const data = DAYS.map((d) => ({ label: dayLabel(d), short: dayLabel(d, true), value: stats.bookingsByWeekday[d] ?? 0, day: d }))
  const max = Math.max(...data.map((d) => d.value))
  return (
    <div className="h-56">
      <ResponsiveContainer width="100%" height="100%">
        <BarChart data={data} margin={{ top: 8, right: 8, bottom: 0, left: -16 }} barCategoryGap="28%">
          <CartesianGrid vertical={false} stroke={GRID} />
          <XAxis dataKey="short" tickLine={false} axisLine={false} tick={{ fill: AXIS, fontSize: 12 }} />
          <YAxis allowDecimals={false} tickLine={false} axisLine={false} tick={{ fill: AXIS, fontSize: 12 }} />
          <Tooltip cursor={{ fill: '#eef2ff' }} content={<Tip unit="bookings" />} />
          <Bar dataKey="value" radius={[4, 4, 0, 0]} isAnimationActive={false}>
            {data.map((d) => (
              <Cell key={d.day} fill={max > 0 && d.value === max ? PEAK : BAR} />
            ))}
          </Bar>
        </BarChart>
      </ResponsiveContainer>
    </div>
  )
}

export function HourChart({ stats }: { stats: DashboardStats }) {
  const all = stats.bookingsByHour.map((value, hour) => ({ hour, label: `${formatHour(hour)} - ${formatHour((hour + 1) % 24)}`, short: String(hour).padStart(2, '0'), value }))
  // trim empty hours at both ends so the business day fills the chart
  const first = all.findIndex((d) => d.value > 0)
  const last = all.length - 1 - [...all].reverse().findIndex((d) => d.value > 0)
  const data = first === -1 ? all.slice(8, 20) : all.slice(Math.max(0, first - 1), Math.min(24, last + 2))
  const max = Math.max(...data.map((d) => d.value))
  return (
    <div className="h-56">
      <ResponsiveContainer width="100%" height="100%">
        <BarChart data={data} margin={{ top: 8, right: 8, bottom: 0, left: -16 }} barCategoryGap="20%">
          <CartesianGrid vertical={false} stroke={GRID} />
          <XAxis dataKey="short" tickLine={false} axisLine={false} tick={{ fill: AXIS, fontSize: 12 }} />
          <YAxis allowDecimals={false} tickLine={false} axisLine={false} tick={{ fill: AXIS, fontSize: 12 }} />
          <Tooltip cursor={{ fill: '#eef2ff' }} content={<Tip unit="bookings" />} />
          <Bar dataKey="value" radius={[4, 4, 0, 0]} isAnimationActive={false}>
            {data.map((d) => (
              <Cell key={d.hour} fill={max > 0 && d.value === max ? PEAK : BAR} />
            ))}
          </Bar>
        </BarChart>
      </ResponsiveContainer>
    </div>
  )
}

export function UtilizationChart({ stats }: { stats: DashboardStats }) {
  const data = stats.staff.map((s) => ({
    label: s.name,
    value: Math.round(s.utilizationPercent),
    detail: `${formatMinutes(s.bookedMinutes)} booked of ${formatMinutes(s.workingMinutes)} working`,
  }))
  return (
    <div style={{ height: Math.max(120, data.length * 44 + 24) }}>
      <ResponsiveContainer width="100%" height="100%">
        <BarChart data={data} layout="vertical" margin={{ top: 0, right: 40, bottom: 0, left: 8 }} barCategoryGap="30%">
          <CartesianGrid horizontal={false} stroke={GRID} />
          <XAxis type="number" domain={[0, 100]} tickFormatter={(v: number) => `${v}%`} tickLine={false} axisLine={false} tick={{ fill: AXIS, fontSize: 12 }} />
          <YAxis type="category" dataKey="label" width={110} tickLine={false} axisLine={false} tick={{ fill: '#334155', fontSize: 13 }} />
          <Tooltip cursor={{ fill: '#eef2ff' }} content={<Tip unit="% utilised" />} />
          <Bar
            dataKey="value"
            fill={PEAK}
            radius={[0, 4, 4, 0]}
            isAnimationActive={false}
            label={{ position: 'right', fill: '#334155', fontSize: 12, formatter: (v: unknown) => `${v}%` }}
          />
        </BarChart>
      </ResponsiveContainer>
    </div>
  )
}
