import { useQueryClient } from '@tanstack/react-query'
import { ArrowLeft } from 'lucide-react'
import { useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import { Page, Section } from '../../components/layout/Page'
import { Button } from '../../components/ui/Button'
import { GenerationStatus } from '../../components/ui/GenerationStatus'
import { EmptyState } from '../../components/ui/states'
import { toast, toastError } from '../../components/ui/toast'
import { formatPeriod } from '../../lib/dates'
import { useGeneration } from '../../lib/generation'
import { IDEA_LIMITS, useIdeaMutations } from '../ideas/api'
import { AccountGate, AccountSelect } from './AccountGate'
import { useAccount } from './useAccount'
import { requestCoachReport, type CoachReport, type SocialAccount } from './api'
import { reportMonths } from './metrics'

const trends: Record<CoachReport['performanceAssessment']['trend'], string> = {
  IMPROVED: 'A stronger month',
  DECLINED: 'A slower month',
  STABLE: 'A steady month',
  MIXED: 'A mixed month',
  INSUFFICIENT_DATA: 'Not enough data yet',
}

function Report({ report, saved, onSaved }: { report: CoachReport; saved: Record<string, string>; onSaved: (index: number, id: string) => void }) {
  const { create } = useIdeaMutations()
  const client = useQueryClient()
  const period = (p: CoachReport['currentPeriod']) => formatPeriod(p.startDate, p.endDate)
  const { performanceAssessment: assessment } = report
  return (
    <div className="max-w-[760px]">
      <p className="text-small text-ink-muted">
        {report.channelName}, {period(report.currentPeriod)} compared with {period(report.previousPeriod)}
      </p>
      <h2 className="mt-1 text-title">{trends[assessment.trend]}</h2>
      <p className="mt-2 text-read">{assessment.summary}</p>
      <ul className="mt-3 list-disc pl-5 text-ink-muted">
        {assessment.keyEvidence.map((line) => (
          <li key={line}>{line}</li>
        ))}
      </ul>
      <Section title="What to do next">
        <ol>
          {report.recommendations.map((item, i) => (
            <li key={i} className="grid grid-cols-[2rem_1fr] border-b border-line py-4">
              <span className="font-display text-section font-semibold text-link">{i + 1}</span>
              <div>
                <h3 className="text-section">
                  {item.title}
                  {item.priority === 'HIGH' && <span className="ml-2 rounded-sm bg-mustard-soft px-1.5 py-0.5 font-body text-small font-medium text-mustard-ink">Start here</span>}
                </h3>
                <p className="mt-1">{item.description}</p>
                <p className="mt-2">
                  <strong className="font-semibold">Next step:</strong> {item.nextStep}
                </p>
                <p className="mt-2 text-small text-ink-muted">
                  {item.reason} {item.supportingEvidence}
                </p>
              </div>
            </li>
          ))}
        </ol>
      </Section>
      {report.strengths.length > 0 && (
        <Section title="What’s working">
          {report.strengths.map((item, i) => (
            <div key={i} className="border-b border-line py-3">
              <h3 className="font-body text-ui font-semibold">{item.title}</h3>
              <p>{item.explanation}</p>
              <p className="mt-1 text-small text-ink-muted">{item.supportingEvidence}</p>
            </div>
          ))}
        </Section>
      )}
      {report.improvementOpportunities.length > 0 && (
        <Section title="Room to improve">
          {report.improvementOpportunities.map((item, i) => (
            <div key={i} className="border-b border-line py-3">
              <h3 className="font-body text-ui font-semibold">{item.title}</h3>
              <p>{item.explanation}</p>
              <p className="mt-1">{item.practicalAction}</p>
              <p className="mt-1 text-small text-ink-muted">{item.supportingEvidence}</p>
            </div>
          ))}
        </Section>
      )}
      <Section title="Ideas to test">
        <ul className="mt-4 grid gap-4">
          {report.nextVideoIdeas.map((idea, i) => (
            <li key={i} className="slip bg-mustard-soft p-5">
              <h3 className="pr-6 text-section">{idea.suggestedTitle}</h3>
              <p className="mt-1.5">{idea.concept}</p>
              <p className="mt-3 border-l-2 border-dotted border-mustard-ink pl-3">“{idea.suggestedHook}”</p>
              <p className="mt-3 text-small text-mustard-ink">
                {idea.whyWorthTesting} {idea.observedSignal}
              </p>
              <div className="mt-3">
                {saved[i] ? (
                  <Link to={`/app/ideas/${saved[i]}`} className="font-medium text-sage-ink underline underline-offset-4">
                    In your vault
                  </Link>
                ) : (
                  <Button
                    size="sm"
                    disabled={create.isPending}
                    onClick={async () => {
                      try {
                        const result = await create.mutateAsync({
                          title: idea.suggestedTitle.slice(0, IDEA_LIMITS.title),
                          description: [idea.concept, `Opening: ${idea.suggestedHook}`, `Why test it: ${idea.whyWorthTesting}`].join('\n\n').slice(0, IDEA_LIMITS.description),
                          category: null,
                        })
                        client.setQueryData(['ideas', 'one', result.id], result)
                        onSaved(i, result.id)
                        toast('Added to your Idea Vault')
                      } catch (error) {
                        toastError(error)
                      }
                    }}
                  >
                    Keep this idea
                  </Button>
                )}
              </div>
            </li>
          ))}
        </ul>
      </Section>
      <Section title="What this can’t see">
        <ul className="mt-3 list-disc pl-5 text-ink-muted">
          {report.analysisLimitations.map((line) => (
            <li key={line}>{line}</li>
          ))}
        </ul>
      </Section>
    </div>
  )
}

function Coach({ account }: { account: SocialAccount }) {
  const months = useMemo(() => reportMonths(12), [])
  const [month, setMonth] = useState(months[0].value)
  const generation = useGeneration<CoachReport>(`coach.${account.accountId}`)
  const { stored } = generation
  return (
    <>
      <form
        className="mb-8 flex flex-wrap items-end gap-3"
        onSubmit={(event) => {
          event.preventDefault()
          generation.run(month, (signal) => requestCoachReport({ accountId: account.accountId, month }, signal))
        }}
      >
        <label>
          <span className="mb-1.5 block font-medium">Month</span>
          <select className="field w-auto" value={month} onChange={(e) => setMonth(e.target.value)}>
            {months.map((m) => (
              <option key={m.value} value={m.value}>
                {m.label}
              </option>
            ))}
          </select>
        </label>
        <Button type="submit" variant={stored ? 'secondary' : 'primary'} className="h-11" busy={generation.running}>
          {stored ? 'Review this month' : 'Review my month'}
        </Button>
      </form>
      <GenerationStatus {...generation} doing="Reading your month" />
      {stored ? (
        <>
          <Report report={stored.result} saved={stored.saved} onSaved={(index, id) => generation.markSaved({ [index]: id })} />
          <p className="mt-8 text-small text-ink-muted">
            This report is kept only in this browser.{' '}
            <button type="button" className="text-link underline" onClick={generation.clear}>
              Remove it
            </button>
          </p>
        </>
      ) : (
        !generation.running && (
          <EmptyState title="Look back, then forward" note="and round we go">
            The coach compares a month with the one before, then suggests what to change and what to try.
          </EmptyState>
        )
      )}
    </>
  )
}

export default function CoachPage() {
  const state = useAccount()
  return (
    <Page title="Performance Coach" width="wide" actions={<AccountSelect {...state} />}>
      <Link to="/app/analytics" className="mb-5 inline-flex min-h-8 items-center gap-1.5 text-ink-muted hover:text-ink">
        <ArrowLeft className="size-4" /> Analytics
      </Link>
      <AccountGate state={state} purpose="The coach works from your channel’s real figures.">
        {(account) => <Coach key={account.accountId} account={account} />}
      </AccountGate>
    </Page>
  )
}
