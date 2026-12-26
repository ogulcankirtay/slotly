import { lazy, Suspense, useState, type ReactNode } from 'react'
import { statsApi } from '../api/endpoints'
import { Alert, Card, CardHeader, EmptyState, Loading, PageHeader, Segmented } from '../components/ui'
import { useBusiness } from '../lib/business'
import { addDays, dayLabel, formatDay, formatHour, formatMoney, formatPercent, timeZoneLabel, todayIn } from '../lib/format'
import { useAsync, useDocumentTitle } from '../lib/hooks'

// Recharts is heavy: keep it out of the main bundle.
const charts = () => import('../components/InsightsCharts')
const WeekdayChart = lazy(() => charts().then((m) => ({ default: m.WeekdayChart })))
const HourChart = lazy(() => charts().then((m) => ({ default: m.HourChart })))
const UtilizationChart = lazy(() => charts().then((m) => ({ default: m.UtilizationChart })))

type Range = 7 | 30 | 90

function Kpi({ label, value, hint }: { label: string; value: ReactNode; hint?: ReactNode }) {
  return (
    <Card className="p-4">
      <p className="text-xs font-medium uppercase tracking-wide text-slate-500">{label}</p>
      <p className="mt-1 text-2xl font-semibold tabular-nums tracking-tight text-slate-900">{value}</p>
      {hint && <p className="mt-0.5 text-xs text-slate-500">{hint}</p>}
    </Card>
  )
}

export function Insights() {
  useDocumentTitle('Insights')
  const { business } = useBusiness()
  const [range, setRange] = useState<Range>(30)
  const to = todayIn(business.timezone)
  const from = addDays(to, -(range - 1))
  const stats = useAsync(() => statsApi.get(business.id, from, to), [business.id, from, to])
  const s = stats.data

  return (
    <div>
      <PageHeader
        title="Insights"
        subtitle={`${formatDay(from)} - ${formatDay(to)}, ${timeZoneLabel(business.timezone)}`}
        actions={
          <Segmented<Range>
            label="Date range"
            value={range}
            onChange={setRange}
            options={[
              { value: 7, label: '7 days' },
              { value: 30, label: '30 days' },
              { value: 90, label: '90 days' },
            ]}
          />
        }
      />
      {stats.error && <Alert>{stats.error}</Alert>}
      {stats.loading && !s ? (
        <Card>
          <Loading />
        </Card>
      ) : s ? (
        <div className={`space-y-6 ${stats.loading ? 'opacity-60' : ''}`}>
          <div className="grid grid-cols-2 gap-4 lg:grid-cols-5">
            <Kpi label="Bookings" value={s.bookings} hint={`${s.confirmed} still upcoming or open`} />
            <Kpi label="Completed" value={s.completed} />
            <Kpi label="No-show rate" value={formatPercent(s.noShowRate, 1)} hint={`${s.noShows} no-show${s.noShows === 1 ? '' : 's'}`} />
            <Kpi label="Cancellations" value={s.cancellations} hint={`${formatPercent(s.cancellationRate, 1)} of bookings`} />
            <Kpi
              label="Est. revenue"
              value={
                s.estimatedRevenue.length === 0 ? (
                  '0'
                ) : (
                  <span className="flex flex-col">
                    {s.estimatedRevenue.map((m) => (
                      <span key={m.currency}>{formatMoney(m.amount, m.currency)}</span>
                    ))}
                  </span>
                )
              }
              hint="Completed and upcoming"
            />
          </div>

          {s.bookings === 0 ? (
            <Card>
              <EmptyState title="No bookings in this period">Share your booking link to start getting appointments.</EmptyState>
            </Card>
          ) : (
            <>
              <div className="grid gap-6 lg:grid-cols-2">
                <Card>
                  <CardHeader
                    title="Bookings by weekday"
                    actions={s.busiestWeekday && <span className="text-xs text-slate-500">Busiest: {dayLabel(s.busiestWeekday)}</span>}
                  />
                  <div className="p-4">
                    <Suspense fallback={<div className="h-56" />}>
                      <WeekdayChart stats={s} />
                    </Suspense>
                  </div>
                </Card>
                <Card>
                  <CardHeader
                    title="Bookings by start hour"
                    actions={s.busiestHour != null && <span className="text-xs text-slate-500">Busiest: {formatHour(s.busiestHour)}</span>}
                  />
                  <div className="p-4">
                    <Suspense fallback={<div className="h-56" />}>
                      <HourChart stats={s} />
                    </Suspense>
                  </div>
                </Card>
              </div>
              <Card>
                <CardHeader title="Staff utilisation" actions={<span className="text-xs text-slate-500">Booked time / working time</span>} />
                <div className="p-4">
                  {s.staff.length === 0 ? (
                    <p className="text-sm text-slate-500">No staff with working hours in this period.</p>
                  ) : (
                    <Suspense fallback={<div className="h-32" />}>
                      <UtilizationChart stats={s} />
                    </Suspense>
                  )}
                </div>
              </Card>
            </>
          )}
        </div>
      ) : null}
    </div>
  )
}
