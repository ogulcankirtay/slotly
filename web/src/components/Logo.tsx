/** Slotly mark: a calendar page with a check in the booked slot. */
export function LogoMark({ className = 'h-8 w-8' }: { className?: string }) {
  return (
    <svg viewBox="0 0 32 32" className={className} aria-hidden="true">
      <defs>
        <linearGradient id="slotly-g" x1="0" y1="0" x2="32" y2="32" gradientUnits="userSpaceOnUse">
          <stop offset="0" stopColor="#6366f1" />
          <stop offset="1" stopColor="#8b5cf6" />
        </linearGradient>
      </defs>
      <rect width="32" height="32" rx="8" fill="url(#slotly-g)" />
      <rect x="7" y="9" width="18" height="16" rx="3" fill="none" stroke="#fff" strokeWidth="2.2" />
      <path d="M7 14h18M12 6.5v4M20 6.5v4" stroke="#fff" strokeWidth="2.2" strokeLinecap="round" />
      <path d="M12.5 19.5l2.5 2.5 4.5-5" fill="none" stroke="#e0e7ff" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  )
}

export function Logo({ dark = true }: { dark?: boolean }) {
  return (
    <span className="inline-flex items-center gap-2.5">
      <LogoMark />
      <span className={`text-lg font-semibold tracking-tight ${dark ? 'text-white' : 'text-slate-900'}`}>Slotly</span>
    </span>
  )
}
