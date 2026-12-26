import { useEffect, useState, type ReactNode } from 'react'
import { NavLink, Outlet, useLocation, useNavigate } from 'react-router'
import { logout } from '../api/client'
import { useUser } from '../lib/auth'
import { useBusiness } from '../lib/business'
import { Logo } from './Logo'
import { Icon, icons } from './ui'

const nav: { to: string; label: string; icon: string; end?: boolean }[] = [
  { to: '/', label: 'Calendar', icon: icons.calendar, end: true },
  { to: '/appointments', label: 'Appointments', icon: 'M8 6h13M8 12h13M8 18h13M3 6h.01M3 12h.01M3 18h.01' },
  { to: '/services', label: 'Services', icon: 'M20.6 13.4 13.4 20.6a2 2 0 0 1-2.8 0L3 13V3h10l7.6 7.6a2 2 0 0 1 0 2.8ZM7.5 7.5h.01' },
  { to: '/staff', label: 'Staff', icon: 'M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2M9 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8Zm13 10v-2a4 4 0 0 0-3-3.9M16 3.1a4 4 0 0 1 0 7.8' },
  { to: '/insights', label: 'Insights', icon: 'M3 3v18h18M7 15l4-4 3 3 6-6' },
  { to: '/settings', label: 'Settings', icon: 'M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6Zm7.4-3a7.4 7.4 0 0 0-.1-1.2l2-1.6-2-3.4-2.4 1a7.3 7.3 0 0 0-2-1.2L14.5 3h-4l-.4 2.6a7.3 7.3 0 0 0-2 1.2l-2.4-1-2 3.4 2 1.6a7.4 7.4 0 0 0 0 2.4l-2 1.6 2 3.4 2.4-1a7.3 7.3 0 0 0 2 1.2l.4 2.6h4l.4-2.6a7.3 7.3 0 0 0 2-1.2l2.4 1 2-3.4-2-1.6c.1-.4.1-.8.1-1.2Z' },
]

function NavItem({ to, label, icon, end }: (typeof nav)[number]) {
  return (
    <NavLink
      to={to}
      end={end}
      className={({ isActive }) =>
        `flex items-center gap-3 rounded-md px-3 py-2 text-sm font-medium transition-colors ${
          isActive ? 'bg-indigo-500/15 text-white ring-1 ring-inset ring-indigo-400/30' : 'text-slate-300 hover:bg-slate-800/60 hover:text-white'
        }`
      }
    >
      <Icon d={icon} />
      {label}
    </NavLink>
  )
}

function BusinessSwitcher() {
  const { business, businesses, select } = useBusiness()
  const navigate = useNavigate()

  if (businesses.length === 1) {
    return (
      <div className="rounded-md bg-slate-800/60 px-3 py-2">
        <p className="text-[11px] font-medium uppercase tracking-wide text-slate-400">Business</p>
        <p className="truncate text-sm font-medium text-white">{business.name}</p>
      </div>
    )
  }
  return (
    <div>
      <label htmlFor="business-switcher" className="mb-1 block px-1 text-[11px] font-medium uppercase tracking-wide text-slate-400">
        Business
      </label>
      <select
        id="business-switcher"
        value={business.id}
        onChange={(e) => {
          select(Number(e.target.value))
          navigate('/')
        }}
        className="block w-full rounded-md border-0 bg-slate-800 px-3 py-2 text-sm font-medium text-white ring-1 ring-inset ring-slate-700 focus:ring-2 focus:ring-indigo-500 focus:outline-none"
      >
        {businesses.map((b) => (
          <option key={b.id} value={b.id}>
            {b.name}
          </option>
        ))}
      </select>
    </div>
  )
}

function Sidebar({ footer }: { footer: ReactNode }) {
  return (
    <div className="flex h-full flex-col bg-slate-900 px-3 py-5">
      <div className="px-2">
        <Logo />
      </div>
      <div className="mt-6">
        <BusinessSwitcher />
      </div>
      <nav className="mt-6 flex flex-1 flex-col gap-1" aria-label="Main">
        {nav.map((item) => (
          <NavItem key={item.to} {...item} />
        ))}
        <NavLink
          to="/businesses/new"
          className="mt-4 flex items-center gap-3 rounded-md px-3 py-2 text-sm text-slate-400 hover:bg-slate-800/60 hover:text-white"
        >
          <Icon d={icons.plus} />
          Add a business
        </NavLink>
      </nav>
      {footer}
    </div>
  )
}

export function Layout() {
  const user = useUser()
  const navigate = useNavigate()
  const location = useLocation()
  const [open, setOpen] = useState(false)

  useEffect(() => setOpen(false), [location.pathname])

  const onLogout = async () => {
    await logout()
    navigate('/login', { replace: true })
  }

  const footer = (
    <div className="mt-6 border-t border-slate-800 px-2 pt-4">
      <p className="truncate text-sm font-medium text-white">{user?.displayName}</p>
      <p className="truncate text-xs text-slate-400">{user?.email}</p>
      <button
        type="button"
        onClick={onLogout}
        className="mt-3 w-full rounded-md px-3 py-1.5 text-left text-sm text-slate-300 ring-1 ring-slate-700 hover:bg-slate-800 hover:text-white"
      >
        Sign out
      </button>
    </div>
  )

  return (
    <div className="min-h-full">
      {/* desktop sidebar */}
      <aside className="fixed inset-y-0 left-0 z-30 hidden w-60 lg:block">
        <Sidebar footer={footer} />
      </aside>

      {/* mobile top bar + drawer */}
      <div className="sticky top-0 z-30 flex items-center justify-between bg-slate-900 px-4 py-3 lg:hidden">
        <Logo />
        <button
          type="button"
          onClick={() => setOpen(true)}
          className="rounded-md p-2 text-slate-300 hover:bg-slate-800 hover:text-white"
          aria-label="Open menu"
        >
          <Icon d="M4 6h16M4 12h16M4 18h16" />
        </button>
      </div>
      {open && (
        <div className="fixed inset-0 z-40 lg:hidden" role="dialog" aria-modal="true">
          <div className="absolute inset-0 bg-slate-950/60" onClick={() => setOpen(false)} />
          <div className="absolute inset-y-0 left-0 w-64">
            <Sidebar footer={footer} />
          </div>
        </div>
      )}

      <main className="lg:pl-60">
        <div className="mx-auto max-w-7xl px-4 py-8 sm:px-6 lg:px-8">
          <Outlet />
        </div>
      </main>
    </div>
  )
}
