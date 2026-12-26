import { useEffect, useRef } from 'react'
import { addDays, formatDayParts } from '../lib/format'

/**
 * Horizontal, scrollable strip of days from {@code start} for {@code count} days.
 * Large touch targets for the public booking pages.
 */
export function DateStrip({
  start,
  count,
  value,
  onChange,
  today,
}: {
  start: string
  count: number
  value: string
  onChange: (day: string) => void
  today: string
}) {
  const days = Array.from({ length: Math.max(1, count) }, (_, i) => addDays(start, i))
  const scroller = useRef<HTMLDivElement>(null)

  useEffect(() => {
    scroller.current
      ?.querySelector<HTMLElement>('[aria-pressed="true"]')
      ?.scrollIntoView({ block: 'nearest', inline: 'center', behavior: 'smooth' })
  }, [value])

  const scroll = (dir: number) => scroller.current?.scrollBy({ left: dir * 280, behavior: 'smooth' })

  return (
    <div className="relative">
      <button
        type="button"
        onClick={() => scroll(-1)}
        className="absolute -left-2 top-1/2 z-10 hidden h-9 w-9 -translate-y-1/2 items-center justify-center rounded-full bg-white text-slate-600 shadow ring-1 ring-slate-200 hover:text-slate-900 sm:flex"
        aria-label="Earlier days"
      >
        <svg viewBox="0 0 24 24" className="h-5 w-5" fill="none" stroke="currentColor" strokeWidth="2" aria-hidden="true">
          <path d="M15 18l-6-6 6-6" />
        </svg>
      </button>
      <div ref={scroller} className="no-scrollbar flex snap-x gap-2 overflow-x-auto px-0.5 py-1 sm:px-8">
        {days.map((day) => {
          const p = formatDayParts(day)
          const selected = day === value
          return (
            <button
              key={day}
              type="button"
              aria-pressed={selected}
              aria-label={`${p.weekday} ${p.day} ${p.month}`}
              onClick={() => onChange(day)}
              className={`flex min-w-[4.25rem] shrink-0 snap-start flex-col items-center rounded-xl border px-2 py-2.5 transition-colors ${
                selected
                  ? 'border-indigo-600 bg-indigo-600 text-white shadow-md shadow-indigo-600/20'
                  : 'border-slate-200 bg-white text-slate-700 hover:border-indigo-300 hover:bg-indigo-50'
              }`}
            >
              <span className={`text-xs font-medium uppercase ${selected ? 'text-indigo-100' : 'text-slate-500'}`}>
                {day === today ? 'Today' : p.weekday}
              </span>
              <span className="mt-0.5 text-xl font-semibold leading-tight">{p.day}</span>
              <span className={`text-xs ${selected ? 'text-indigo-100' : 'text-slate-500'}`}>{p.month}</span>
            </button>
          )
        })}
      </div>
      <button
        type="button"
        onClick={() => scroll(1)}
        className="absolute -right-2 top-1/2 z-10 hidden h-9 w-9 -translate-y-1/2 items-center justify-center rounded-full bg-white text-slate-600 shadow ring-1 ring-slate-200 hover:text-slate-900 sm:flex"
        aria-label="Later days"
      >
        <svg viewBox="0 0 24 24" className="h-5 w-5" fill="none" stroke="currentColor" strokeWidth="2" aria-hidden="true">
          <path d="M9 18l6-6-6-6" />
        </svg>
      </button>
    </div>
  )
}
