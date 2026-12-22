import { useReducedMotion } from 'motion/react'
import { Link } from 'react-router-dom'
import { Thread } from '../../components/doodles/Thread'
import { Logo } from '../../components/navigation/Logo'
import { Button } from '../../components/ui/Button'
import { useSession } from '../../lib/session'
import { useMediaQuery } from '../../lib/useMediaQuery'
import { usePageTitle } from '../../lib/usePageTitle'
import { StoryStage } from './StoryStage'
import { StoryStatic } from './StoryStatic'

const does = [
  { title: 'Keeps your ideas', text: 'Catch them in one line, sort them out later.' },
  { title: 'Drafts with you', text: 'Hooks, scripts and versions for Shorts, Reels, captions and LinkedIn, all yours to edit.' },
  { title: 'Plans the week', text: 'Content and tasks on one calendar, with reminders by email.' },
  { title: 'Learns your style', text: 'From what you tell it, and from your YouTube channel if you connect one.' },
]
const doesNot = [
  { title: 'Post for you', text: 'You publish. CrewMate keeps track.' },
  { title: 'Read other platforms', text: 'Analytics work with YouTube only for now.' },
  { title: 'Need a brand', text: 'Or a channel, or a following. One idea is enough.' },
]

export default function LandingPage() {
  usePageTitle('CrewMate')
  const signedIn = useSession().status !== 'anonymous'
  const reduced = useReducedMotion()
  // The pinned story needs room for text beside the desk; everyone else gets chapters in normal flow.
  const roomy = useMediaQuery('(min-width: 1024px) and (min-height: 640px)')
  const start = signedIn ? { to: '/app', label: 'Open workspace' } : { to: '/register', label: 'Get started' }

  return (
    <div className="bg-paper">
      <a href="#start" className="sr-only z-50 rounded-md bg-ink px-4 py-2 text-white focus:not-sr-only focus:fixed focus:top-3 focus:left-3">
        Skip the story
      </a>
      <header className="fixed inset-x-0 top-0 z-30 bg-paper/95 px-4 sm:px-[5vw]">
        <div className="mx-auto flex h-16 max-w-[1320px] items-center justify-between">
          <Link to="/" aria-label="CrewMate home">
            <Logo />
          </Link>
          <div className="flex items-center gap-1 sm:gap-2">
            {!signedIn && (
              <Button asChild variant="quiet">
                <Link to="/login">Sign in</Link>
              </Button>
            )}
            <Button asChild variant="primary">
              <Link to={start.to}>{start.label}</Link>
            </Button>
          </div>
        </div>
      </header>
      <main>
        {roomy && !reduced ? <StoryStage /> : <StoryStatic />}
        <section id="start" className="relative overflow-hidden bg-mustard px-5 py-24 sm:py-32">
          <Thread className="pointer-events-none absolute top-[48%] left-[52%] w-[56%] text-ink/30 max-md:hidden" />
          <div className="relative mx-auto max-w-[1080px]">
            <h2 className="max-w-[12ch] text-[clamp(2.75rem,8vw,6.5rem)] leading-[0.95] tracking-[-0.04em]">Start with one idea.</h2>
            <p className="mt-6 max-w-[38ch] text-lg">The one that came back to you while you were scrolling. Write it down before it goes.</p>
            <Button asChild size="lg" className="mt-8 border-ink! bg-ink! text-white! hover:bg-ink/85!">
              <Link to={start.to}>{signedIn ? 'Open workspace' : 'Write it down'}</Link>
            </Button>
          </div>
        </section>
        <section className="mx-auto grid max-w-[1080px] gap-14 px-5 py-20 md:grid-cols-[3fr_2fr] md:gap-20">
          <div>
            <h2 className="text-title">What CrewMate does</h2>
            <dl className="mt-5">
              {does.map((item) => (
                <div key={item.title} className="border-t border-line-strong py-4 sm:grid sm:grid-cols-[11rem_1fr] sm:gap-4">
                  <dt className="font-semibold">{item.title}</dt>
                  <dd className="text-ink-muted">{item.text}</dd>
                </div>
              ))}
            </dl>
          </div>
          <div>
            <h2 className="text-title">What it doesn’t</h2>
            <dl className="mt-5">
              {doesNot.map((item) => (
                <div key={item.title} className="border-t border-dotted border-line-strong py-4">
                  <dt className="font-semibold">{item.title}</dt>
                  <dd className="text-ink-muted">{item.text}</dd>
                </div>
              ))}
            </dl>
          </div>
        </section>
      </main>
      <footer className="border-t border-line-strong/50 px-5 py-8">
        <div className="mx-auto flex max-w-[1080px] flex-wrap items-center justify-between gap-4">
          <Logo />
          <p className="text-ink-muted">From a random thought to something worth sharing.</p>
        </div>
      </footer>
    </div>
  )
}
