import { useNavigate } from 'react-router'
import { logout } from '../api/client'
import { businessesApi } from '../api/endpoints'
import type { Business } from '../api/types'
import { BusinessForm } from '../components/BusinessForm'
import { Logo } from '../components/Logo'
import { useToast } from '../components/Toast'
import { Card, PageHeader } from '../components/ui'
import { useBusiness } from '../lib/business'
import { useDocumentTitle } from '../lib/hooks'

/** First-run screen: the account has no business yet. */
export function Onboarding({ onCreated }: { onCreated: (b: Business) => void }) {
  useDocumentTitle('Set up your business')
  const navigate = useNavigate()

  return (
    <div className="min-h-full bg-slate-50">
      <header className="bg-slate-900">
        <div className="mx-auto flex max-w-3xl items-center justify-between px-4 py-4">
          <Logo />
          <button
            type="button"
            onClick={async () => {
              await logout()
              navigate('/login', { replace: true })
            }}
            className="rounded-md px-3 py-1.5 text-sm text-slate-300 ring-1 ring-slate-700 hover:bg-slate-800 hover:text-white"
          >
            Sign out
          </button>
        </div>
      </header>
      <main className="mx-auto max-w-3xl px-4 py-10">
        <div className="mb-8">
          <p className="text-sm font-semibold text-indigo-700">Step 1 of 3</p>
          <h1 className="mt-1 text-2xl font-semibold tracking-tight text-slate-900">Set up your business</h1>
          <p className="mt-1 text-sm text-slate-500">
            This creates your public booking page. Next you will add your services and team, then share the link with your
            customers.
          </p>
        </div>
        <Card className="p-6">
          <BusinessForm submitLabel="Create business" onSubmit={async (req) => onCreated(await businessesApi.create(req))} />
        </Card>
      </main>
    </div>
  )
}

/** Adding another business from inside the app. */
export function NewBusiness() {
  useDocumentTitle('Add a business')
  const { upsert } = useBusiness()
  const navigate = useNavigate()
  const toast = useToast()
  return (
    <div className="max-w-3xl">
      <PageHeader title="Add a business" subtitle="Each business has its own booking page, team and services." />
      <Card className="p-6">
        <BusinessForm
          submitLabel="Create business"
          onSubmit={async (req) => {
            const created = await businessesApi.create(req)
            upsert(created)
            toast(`${created.name} created`)
            navigate('/services')
          }}
        />
      </Card>
    </div>
  )
}
