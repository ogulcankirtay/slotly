import { businessesApi } from '../api/endpoints'
import { BusinessForm } from '../components/BusinessForm'
import { CopyButton } from '../components/CopyButton'
import { useToast } from '../components/Toast'
import { Card, CardHeader, Icon, icons, PageHeader } from '../components/ui'
import { useBusiness } from '../lib/business'
import { useDocumentTitle } from '../lib/hooks'

/** The booking page URL on this host (the backend's bookingUrl uses its configured public URL). */
export function bookingLink(slug: string): string {
  return `${window.location.origin}/book/${slug}`
}

export function Settings() {
  useDocumentTitle('Settings')
  const { business, upsert } = useBusiness()
  const toast = useToast()
  const url = business.bookingUrl || bookingLink(business.slug)

  return (
    <div className="max-w-3xl space-y-6">
      <PageHeader title="Settings" subtitle="Business details and the rules for online booking." />

      <Card>
        <CardHeader title="Your booking page" />
        <div className="space-y-3 p-4">
          <p className="text-sm text-slate-600">
            Share this link on your website, Instagram bio, Google Business profile or WhatsApp. Customers book without an
            account.
          </p>
          <div className="flex items-center gap-2 rounded-md bg-slate-50 px-3 py-2 ring-1 ring-inset ring-slate-200">
            <code className="min-w-0 flex-1 truncate font-mono text-sm text-slate-800">{url}</code>
            <CopyButton text={url} />
          </div>
          <a
            href={`/book/${business.slug}`}
            target="_blank"
            rel="noreferrer"
            className="inline-flex items-center gap-1.5 text-sm font-medium text-indigo-700 hover:text-indigo-900"
          >
            Open booking page
            <Icon d={icons.external} className="h-4 w-4" />
          </a>
        </div>
      </Card>

      <Card className="p-6">
        <BusinessForm
          key={business.id}
          business={business}
          submitLabel="Save changes"
          onSubmit={async (req) => {
            upsert(await businessesApi.update(business.id, req))
            toast('Settings saved')
          }}
        />
      </Card>
    </div>
  )
}
