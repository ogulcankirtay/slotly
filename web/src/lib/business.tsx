import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react'
import { errorMessage } from '../api/client'
import { businessesApi } from '../api/endpoints'
import type { Business } from '../api/types'
import { Alert, Button, Spinner } from '../components/ui'
import { Onboarding } from '../pages/Onboarding'

const SELECTED_KEY = 'slotly-pref.businessId'

interface BusinessContextValue {
  business: Business
  businesses: Business[]
  select: (id: number) => void
  /** Replace a business after an update, or add a newly created one and switch to it. */
  upsert: (business: Business) => void
}

const BusinessContext = createContext<BusinessContextValue | null>(null)

export function useBusiness(): BusinessContextValue {
  const value = useContext(BusinessContext)
  if (!value) throw new Error('useBusiness outside BusinessGate')
  return value
}

function storedSelection(): number | null {
  const raw = localStorage.getItem(SELECTED_KEY)
  return raw ? Number(raw) : null
}

/**
 * Loads the user's businesses and keeps the selected one. With no business yet, shows
 * the onboarding form instead of the app.
 */
export function BusinessGate({ children }: { children: ReactNode }) {
  const [businesses, setBusinesses] = useState<Business[] | null>(null)
  const [selectedId, setSelectedId] = useState<number | null>(() => storedSelection())
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(async () => {
    setError(null)
    try {
      setBusinesses(await businessesApi.list())
    } catch (e) {
      setError(errorMessage(e))
    }
  }, [])

  useEffect(() => {
    void load()
  }, [load])

  const select = useCallback((id: number) => {
    localStorage.setItem(SELECTED_KEY, String(id))
    setSelectedId(id)
  }, [])

  const upsert = useCallback(
    (b: Business) => {
      setBusinesses((list) => {
        const current = list ?? []
        return current.some((x) => x.id === b.id) ? current.map((x) => (x.id === b.id ? b : x)) : [...current, b]
      })
      select(b.id)
    },
    [select],
  )

  const business = useMemo(() => {
    if (!businesses?.length) return null
    return businesses.find((b) => b.id === selectedId) ?? businesses[0]
  }, [businesses, selectedId])

  if (error && !businesses) {
    return (
      <div className="flex min-h-full items-center justify-center px-4">
        <div className="w-full max-w-sm space-y-3 text-center">
          <Alert>{error}</Alert>
          <Button variant="primary" onClick={() => void load()}>
            Try again
          </Button>
        </div>
      </div>
    )
  }
  if (!businesses) {
    return (
      <div className="flex min-h-full items-center justify-center gap-2 text-sm text-slate-500" role="status">
        <Spinner /> Loading...
      </div>
    )
  }
  if (!business) return <Onboarding onCreated={upsert} />

  return (
    <BusinessContext.Provider value={{ business, businesses, select, upsert }}>{children}</BusinessContext.Provider>
  )
}
