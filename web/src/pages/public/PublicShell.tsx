import type { ReactNode } from 'react'
import { LogoMark } from '../../components/Logo'
import { Icon, icons } from '../../components/ui'

/** Light, friendly frame for customer-facing pages. */
export function PublicShell({ children }: { children: ReactNode }) {
  return (
    <div className="flex min-h-full flex-col bg-gradient-to-b from-indigo-50/70 via-white to-white">
      <main className="mx-auto w-full max-w-2xl flex-1 px-4 pt-6 pb-16 sm:pt-10">{children}</main>
      <footer className="pb-6 text-center text-xs text-slate-400">
        <span className="inline-flex items-center gap-1.5">
          <LogoMark className="h-4 w-4" /> Booking by Slotly
        </span>
      </footer>
    </div>
  )
}

export function BusinessHeader({ name, address, phone }: { name: string; address?: string; phone?: string }) {
  return (
    <header className="mb-6 flex items-start gap-4">
      <span className="flex h-14 w-14 shrink-0 items-center justify-center rounded-2xl bg-indigo-600 text-xl font-semibold text-white shadow-lg shadow-indigo-600/20">
        {name.trim().charAt(0).toUpperCase()}
      </span>
      <div className="min-w-0">
        <h1 className="text-2xl font-semibold tracking-tight text-slate-900">{name}</h1>
        <div className="mt-1 flex flex-col gap-1 text-sm text-slate-600 sm:flex-row sm:flex-wrap sm:gap-x-4">
          {address && (
            <a
              href={`https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(address)}`}
              target="_blank"
              rel="noreferrer"
              className="inline-flex items-center gap-1.5 hover:text-indigo-700"
            >
              <Icon d={icons.pin} className="h-4 w-4 text-slate-400" /> {address}
            </a>
          )}
          {phone && (
            <a href={`tel:${phone.replace(/[^+0-9]/g, '')}`} className="inline-flex items-center gap-1.5 hover:text-indigo-700">
              <Icon d={icons.phone} className="h-4 w-4 text-slate-400" /> {phone}
            </a>
          )}
        </div>
      </div>
    </header>
  )
}

export function PublicCard({ children, className = '' }: { children: ReactNode; className?: string }) {
  return <div className={`rounded-2xl border border-slate-200 bg-white p-5 shadow-sm sm:p-6 ${className}`}>{children}</div>
}

export function PublicError({ title, children }: { title: string; children?: ReactNode }) {
  return (
    <PublicShell>
      <div className="py-20 text-center">
        <p className="text-lg font-semibold text-slate-900">{title}</p>
        {children && <p className="mx-auto mt-2 max-w-sm text-sm text-slate-500">{children}</p>}
      </div>
    </PublicShell>
  )
}

/** A big, touch-friendly primary button. */
export function BigButton({
  children,
  onClick,
  type = 'button',
  disabled,
  loading,
  variant = 'primary',
}: {
  children: ReactNode
  onClick?: () => void
  type?: 'button' | 'submit'
  disabled?: boolean
  loading?: boolean
  variant?: 'primary' | 'secondary' | 'danger'
}) {
  const styles = {
    primary: 'bg-indigo-600 text-white shadow-lg shadow-indigo-600/20 hover:bg-indigo-700 disabled:bg-indigo-300 disabled:shadow-none',
    secondary: 'bg-white text-slate-800 ring-1 ring-inset ring-slate-300 hover:bg-slate-50 disabled:text-slate-400',
    danger: 'bg-white text-red-700 ring-1 ring-inset ring-red-300 hover:bg-red-50 disabled:text-red-300',
  }[variant]
  return (
    <button
      type={type}
      onClick={onClick}
      disabled={disabled || loading}
      className={`inline-flex min-h-12 w-full items-center justify-center gap-2 rounded-xl px-5 text-base font-semibold transition-colors disabled:cursor-not-allowed ${styles}`}
    >
      {loading && (
        <svg className="h-5 w-5 animate-spin" viewBox="0 0 24 24" fill="none" aria-hidden="true">
          <circle cx="12" cy="12" r="10" stroke="currentColor" strokeOpacity="0.25" strokeWidth="4" />
          <path d="M22 12a10 10 0 0 0-10-10" stroke="currentColor" strokeWidth="4" strokeLinecap="round" />
        </svg>
      )}
      {children}
    </button>
  )
}
