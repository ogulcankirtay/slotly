import { lazy, Suspense, useState, type ReactNode } from 'react'
import { statsApi } from '../api/endpoints'
import { Alert, Button, Card, CardHeader, EmptyState, Loading, PageHeader, Segmented } from '../components/ui'
import { useBusiness } from '../lib/business'
import { addDays, dayLabel, formatDay, formatHour, formatMoney, formatPercent, timeZoneLabel, todayIn } from '../lib/format'
import { useAsync, useDocumentTitle } from '../lib/hooks'

// Recharts is heavy: keep it out of the main bundle.
const charts = () => import('../components/InsightsCharts')
const WeekdayChart = lazy(() => charts().then((m) => ({ default: m.WeekdayChart })))
const HourChart = lazy(() => charts().then((m) => ({ default: m.HourChart })))
const UtilizationChart = lazy(() => charts().then((m) => ({ default: m.UtilizationChart })))

/** Past windows end today; upcoming windows start today (how full the schedule is). */
type Range = 'next7' | 'next30' | 'last30' | 'last90'

const RANGES: Record<Range, { label: string; days: number; upcoming: boolean }> = {
  next7: { label: 'Next 7 days', days: 7, upcoming: true },
  next30: { label: 'Next 30 days', days: 30, upcoming: true },
  last30: { label: 'Last 30 days', days: 30, upcoming: false },
  last90: { label: 'Last 90 days', days: 90, upcoming: false },
}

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
  const [range, setRange] = useState<Range>('last30')
  const { days, upcoming } = RANGES[range]
  const today = todayIn(business.timezone)
  const from = upcoming ? today : addDays(today, -(days - 1))
  const to = upcoming ? addDays(today, days - 1) : today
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
            options={(Object.keys(RANGES) as Range[]).map((value) => ({ value, label: RANGES[value].label }))}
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
            <Kpi label={upcoming ? 'Booked' : 'Bookings'} value={s.bookings} hint={`${s.confirmed} still upcoming or open`} />
            <Kpi label="Completed" value={s.completed} />
            <Kpi label="No-show rate" value={formatPercent(s.noShowRate, 1)} hint={`${s.noShows} no-show${s.noShows === 1 ? '' : 's'}`} />
            <Kpi label="Cancellations" value={s.cancellations} hint={`${formatPercent(s.cancellationRate, 1)} of bookings`} />
            <Kpi
              label={upcoming ? 'Expected revenue' : 'Est. revenue'}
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
              hint={upcoming ? 'Confirmed bookings' : 'Completed and upcoming'}
            />
          </div>

          {s.bookings === 0 ? (
            <Card>
              <EmptyState
                title="No bookings in this period"
                action={
                  !upcoming && (
                    <Button variant="primary" onClick={() => setRange('next30')}>
                      See the next 30 days
                    </Button>
                  )
                }
              >
                {upcoming ? 'Share your booking link to fill your calendar.' : 'Past appointments show up here once their day has come.'}
              </EmptyState>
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
                <CardHeader
                  title={upcoming ? 'Schedule fill' : 'Staff utilisation'}
                  actions={<span className="text-xs text-slate-500">Booked time / working time</span>}
                />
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
