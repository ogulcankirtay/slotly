import type { DaySlots, SlotView } from '../api/types'
import { Spinner } from './ui'

/** Time slot buttons for one day, grouped into morning / afternoon / evening. */
export function SlotGrid({
  slots,
  loading,
  error,
  selected,
  onSelect,
  emptyText = 'No free times on this day. Try another date.',
  compact = false,
}: {
  slots: DaySlots | undefined
  loading: boolean
  error?: string | null
  selected: string | null
  onSelect: (slot: SlotView) => void
  emptyText?: string
  compact?: boolean
}) {
  if (loading && !slots) {
    return (
      <div className="flex items-center justify-center gap-2 py-10 text-sm text-slate-500" role="status">
        <Spinner /> Finding free times...
      </div>
    )
  }
  if (error) return <p className="py-6 text-center text-sm text-red-700">{error}</p>
  if (!slots || slots.slots.length === 0) {
    return <p className="rounded-lg bg-slate-50 px-4 py-8 text-center text-sm text-slate-500">{emptyText}</p>
  }

  const groups: { label: string; items: SlotView[] }[] = [
    { label: 'Morning', items: [] },
    { label: 'Afternoon', items: [] },
    { label: 'Evening', items: [] },
  ]
  for (const s of slots.slots) {
    const h = Number(s.localTime.slice(0, 2))
    groups[h < 12 ? 0 : h < 17 ? 1 : 2].items.push(s)
  }

  return (
    <div className={`space-y-4 ${loading ? 'opacity-60' : ''}`} aria-busy={loading}>
      {groups
        .filter((g) => g.items.length)
        .map((g) => (
          <div key={g.label}>
            <p className="mb-2 text-xs font-semibold uppercase tracking-wide text-slate-500">{g.label}</p>
            <div className={`grid gap-2 ${compact ? 'grid-cols-4 sm:grid-cols-6' : 'grid-cols-3 sm:grid-cols-4 md:grid-cols-5'}`}>
              {g.items.map((s) => {
                const active = s.startsAt === selected
                return (
                  <button
                    key={s.startsAt}
                    type="button"
                    aria-pressed={active}
                    onClick={() => onSelect(s)}
                    className={`rounded-lg border font-semibold tabular-nums transition-colors ${compact ? 'py-2 text-sm' : 'py-3 text-base'} ${
                      active
                        ? 'border-indigo-600 bg-indigo-600 text-white shadow-md shadow-indigo-600/20'
                        : 'border-slate-200 bg-white text-slate-800 hover:border-indigo-400 hover:bg-indigo-50'
                    }`}
                  >
                    {s.localTime}
                  </button>
                )
              })}
            </div>
          </div>
        ))}
    </div>
  )
}
