import { useMemo } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { Page, Section } from '../../components/layout/Page'
import { Button } from '../../components/ui/Button'
import { FilterTabs } from '../../components/ui/FilterTabs'
import { LoadMore } from '../../components/ui/LoadMore'
import { Skeleton } from '../../components/ui/states'
import { formatDate, formatPeriod } from '../../lib/dates'
import { AccountGate, AccountSelect } from './AccountGate'
import { useAccount } from './useAccount'
import { AnalyticsError } from './AnalyticsError'
import { useChannelAnalytics, useVideos, type SocialAccount } from './api'
import { MetricReport } from './MetricReport'
import { formatDuration, formatNumber, formatWatchTime, ranges, reportPeriod } from './metrics'

function Report({ account, days }: { account: SocialAccount; days: string }) {
  const period = useMemo(() => reportPeriod(Number(days)), [days])
  const channel = useChannelAnalytics(account.accountId, period)
  const videos = useVideos(account.accountId, period)
  const items = videos.data?.pages.flatMap((page) => page.items) ?? []
  const search = `?range=${days}&account=${account.accountId}`
  return (
    <>
      <p className="mb-5 text-small text-ink-muted">
        {formatPeriod(period.startDate, period.endDate)}, Pacific time. YouTube’s figures run about two days behind.
      </p>
      {channel.data ? (
        <MetricReport summary={channel.data.summary} daily={channel.data.dailyMetrics} />
      ) : channel.isError ? (
        <AnalyticsError error={channel.error} what="your channel’s figures" onRetry={() => void channel.refetch()} />
      ) : (
        <Skeleton rows={5} />
      )}
      <Section title="Videos" aside="Newest first, figures for this period">
        {videos.isPending ? (
          <Skeleton rows={5} />
        ) : videos.isError && !items.length ? (
          <AnalyticsError error={videos.error} what="your videos" onRetry={() => void videos.refetch()} />
        ) : items.length ? (
          <div className="overflow-x-auto">
            <table className="w-full text-left">
              <thead className="text-small text-ink-muted">
                <tr className="border-b border-line">
                  <th className="py-2 pr-4 font-medium">Video</th>
                  <th className="px-3 py-2 text-right font-medium">Views</th>
                  <th className="px-3 py-2 text-right font-medium max-sm:hidden">Watch time</th>
                  <th className="px-3 py-2 text-right font-medium max-md:hidden">Average view</th>
                  <th className="py-2 pl-3 text-right font-medium max-md:hidden">Likes</th>
                </tr>
              </thead>
              <tbody>
                {items.map((video) => (
                  <tr key={video.videoId} className="border-b border-line hover:bg-sunk/60">
                    <td className="py-2.5 pr-4">
                      <Link to={`/app/analytics/videos/${encodeURIComponent(video.videoId)}${search}`} className="flex items-center gap-3 rounded-sm">
                        {video.thumbnailUrl && <img src={video.thumbnailUrl} alt="" loading="lazy" referrerPolicy="no-referrer" className="aspect-video w-24 shrink-0 rounded-sm bg-sunk object-cover max-sm:w-16" />}
                        <span className="min-w-0">
                          <span className="line-clamp-2 font-medium">{video.title}</span>
                          <span className="text-small text-ink-muted">
                            {[video.publishedAt && formatDate(video.publishedAt), video.privacyStatus && video.privacyStatus !== 'public' && video.privacyStatus].filter(Boolean).join(' · ')}
                          </span>
                        </span>
                      </Link>
                    </td>
                    <td className="px-3 text-right">{formatNumber(video.analytics.views)}</td>
                    <td className="px-3 text-right whitespace-nowrap max-sm:hidden">{formatWatchTime(video.analytics.estimatedMinutesWatched)}</td>
                    <td className="px-3 text-right max-md:hidden">{formatDuration(video.analytics.averageViewDurationSeconds)}</td>
                    <td className="pl-3 text-right max-md:hidden">{formatNumber(video.analytics.likes)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : (
          <p className="py-6 text-ink-muted">This channel has no videos yet.</p>
        )}
        <LoadMore query={videos} />
      </Section>
    </>
  )
}

export default function AnalyticsPage() {
  const state = useAccount()
  const [params, setParams] = useSearchParams()
  const days = ranges.find((r) => r.value === params.get('range'))?.value ?? '28'
  return (
    <Page
      title="Analytics"
      width="wide"
      intro={state.account && state.account.externalAccountName}
      actions={
        state.account?.connectionStatus === 'ACTIVE' && (
          <>
            <AccountSelect {...state} />
            <Button asChild>
              <Link to={`/app/analytics/coach?account=${state.account.accountId}`}>Performance Coach</Link>
            </Button>
          </>
        )
      }
    >
      <AccountGate state={state} purpose="See which videos hold attention, and get coaching based on your own figures.">
        {(account) => (
          <>
            <div className="mb-3">
              <FilterTabs
                label="Period"
                value={days}
                onValue={(value) =>
                  setParams((previous) => {
                    const next = new URLSearchParams(previous)
                    next.set('range', value)
                    return next
                  })
                }
                options={ranges}
              />
            </div>
            <Report key={account.accountId} account={account} days={days} />
          </>
        )}
      </AccountGate>
    </Page>
  )
}
