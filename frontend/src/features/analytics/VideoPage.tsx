import { ArrowLeft, ExternalLink } from 'lucide-react'
import { useMemo } from 'react'
import { Link, useParams, useSearchParams } from 'react-router-dom'
import { Page } from '../../components/layout/Page'
import { Skeleton } from '../../components/ui/states'
import { formatDate, formatPeriod } from '../../lib/dates'
import { AccountGate } from './AccountGate'
import { useAccount } from './useAccount'
import { AnalyticsError } from './AnalyticsError'
import { useVideoAnalytics, type SocialAccount } from './api'
import { MetricReport } from './MetricReport'
import { formatDuration, ranges, reportPeriod } from './metrics'

function VideoReport({ account, videoId, days }: { account: SocialAccount; videoId: string; days: number }) {
  const period = useMemo(() => reportPeriod(days), [days])
  const { data, error, refetch } = useVideoAnalytics(account.accountId, videoId, period)
  if (error && !data) return <AnalyticsError error={error} what="this video" onRetry={() => void refetch()} />
  if (!data) return <Skeleton rows={5} />
  const { video } = data
  return (
    <>
      <div className="mb-7 flex flex-wrap items-start gap-5">
        {video.thumbnailUrl && <img src={video.thumbnailUrl} alt="" referrerPolicy="no-referrer" className="aspect-video w-56 rounded-md bg-sunk object-cover" />}
        <div className="min-w-0 flex-1 basis-64">
          <h2 className="text-section">{video.title}</h2>
          <p className="mt-1 text-ink-muted">
            {[video.publishedAt && `Published ${formatDate(video.publishedAt)}`, video.durationSeconds !== null && formatDuration(video.durationSeconds), video.privacyStatus].filter(Boolean).join(' · ')}
          </p>
          <a href={`https://www.youtube.com/watch?v=${encodeURIComponent(video.videoId)}`} target="_blank" rel="noreferrer" className="mt-2 inline-flex items-center gap-1.5 text-link underline underline-offset-4">
            Watch on YouTube <ExternalLink className="size-4" aria-hidden="true" />
          </a>
        </div>
      </div>
      <p className="mb-5 text-small text-ink-muted">
        {formatPeriod(period.startDate, period.endDate)}, Pacific time
      </p>
      <MetricReport summary={data.summary} daily={data.dailyMetrics} />
    </>
  )
}

export default function VideoPage() {
  const { videoId } = useParams()
  const [params] = useSearchParams()
  const state = useAccount()
  const days = ranges.find((r) => r.value === params.get('range'))?.value ?? '28'
  return (
    <Page title="Video" width="wide">
      <Link to={`/app/analytics?${params}`} className="mb-5 inline-flex min-h-8 items-center gap-1.5 text-ink-muted hover:text-ink">
        <ArrowLeft className="size-4" /> Analytics
      </Link>
      <AccountGate state={state} purpose="Connect the channel this video belongs to.">
        {(account) => <VideoReport account={account} videoId={videoId!} days={Number(days)} />}
      </AccountGate>
    </Page>
  )
}
