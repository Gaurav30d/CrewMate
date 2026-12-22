import { Link } from 'react-router-dom'
import { Thread } from '../components/doodles/Thread'
import { Button } from '../components/ui/Button'
import { usePageTitle } from '../lib/usePageTitle'

export function NotFoundPage() {
  usePageTitle('Page not found')
  return (
    <main id="main" className="m-auto grid max-w-md justify-items-start gap-4 px-5 py-20">
      <Thread className="w-48 text-terracotta" />
      <h1 className="text-title">The thread ends here</h1>
      <p className="text-ink-muted">This page doesn’t exist, or the link to it is old.</p>
      <Button asChild variant="primary">
        <Link to="/app">Go to Overview</Link>
      </Button>
    </main>
  )
}

/** Also catches a page that failed to load after a new version was released. */
export function RouteErrorPage({ inside }: { inside?: boolean }) {
  usePageTitle('Something went wrong')
  return (
    <main id="main" className="m-auto grid max-w-md justify-items-start gap-4 px-5 py-20">
      <h1 className="text-title">This page stopped working</h1>
      <p className="text-ink-muted">{inside ? 'Your saved work and drafts are safe. ' : ''}Reloading usually fixes it.</p>
      <Button variant="primary" onClick={() => window.location.reload()}>
        Reload
      </Button>
    </main>
  )
}
