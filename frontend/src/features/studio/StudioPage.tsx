import { useEffect } from 'react'
import { Navigate, NavLink, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { Page } from '../../components/layout/Page'
import { ErrorState, Skeleton } from '../../components/ui/states'
import { cx } from '../../lib/cx'
import { useIdea } from '../ideas/api'
import { useProfile, type Profile } from '../profile/api'
import type { CreatorContext } from './api'
import { ideaToPrompt } from './compose'
import { HooksTool } from './HooksTool'
import { IdeasTool } from './IdeasTool'
import { RepurposeTool } from './RepurposeTool'
import { ScriptTool } from './ScriptTool'
import { prepareTool, useToolInput, type HooksInput, type RepurposeInput } from './studioState'

const tools = [
  { id: 'ideas', label: 'Ideas', Tool: IdeasTool },
  { id: 'hooks', label: 'Hooks', Tool: HooksTool },
  { id: 'script', label: 'Script', Tool: ScriptTool },
  { id: 'repurpose', label: 'Repurpose', Tool: RepurposeTool },
]

/** Copies a linked idea into the hooks form, then drops it from the address so a reload keeps later edits. */
function LoadIdea({ id }: { id: string }) {
  const { data, error, refetch } = useIdea(id)
  const navigate = useNavigate()
  useEffect(() => {
    if (!data) return
    prepareTool<HooksInput>('hooks', { idea: ideaToPrompt(data) })
    navigate('/app/studio/hooks', { replace: true })
  }, [data, navigate])
  return error ? <ErrorState error={error} what="that idea" onRetry={() => void refetch()} /> : <Skeleton />
}

function LoadItem({ id }: { id: string }) {
  const navigate = useNavigate()
  useEffect(() => {
    prepareTool<RepurposeInput>('repurpose', { libraryItemId: id })
    navigate('/app/studio/repurpose', { replace: true })
  }, [id, navigate])
  return null
}

function Studio({ tool, profile }: { tool: (typeof tools)[number]; profile: Profile | null }) {
  const [context, setContext] = useToolInput<CreatorContext>('context', {
    niche: profile?.niche ?? '',
    targetAudience: profile?.targetAudience ?? '',
    brandVoice: profile?.brandVoice ?? '',
    language: profile?.language ?? '',
  })
  return <tool.Tool key={tool.id} context={context} setContext={setContext} />
}

export default function StudioPage() {
  const { tool: toolId } = useParams()
  const tool = tools.find((t) => t.id === toolId)
  const [params] = useSearchParams()
  const profile = useProfile()
  if (!tool) return <Navigate to="/app/studio/ideas" replace />
  const idea = tool.id === 'hooks' ? params.get('idea') : null
  const item = tool.id === 'repurpose' ? params.get('item') : null
  return (
    <Page title="AI Studio" intro="It offers options. You decide what’s yours." width="wide">
      <nav aria-label="Studio tools" className="mb-8 flex gap-6 overflow-x-auto border-b border-line">
        {tools.map((t) => (
          <NavLink key={t.id} to={`/app/studio/${t.id}`} className={({ isActive }) => cx('-mb-px flex min-h-11 items-center border-b-2', isActive ? 'border-terracotta font-semibold' : 'border-transparent text-ink-muted hover:text-ink')}>
            {t.label}
          </NavLink>
        ))}
      </nav>
      {/* Without a profile, or when it can't load, the studio still works from what is typed in. */}
      {idea ? <LoadIdea id={idea} /> : item ? <LoadItem id={item} /> : profile.isPending ? <Skeleton /> : <Studio tool={tool} profile={profile.data ?? null} />}
    </Page>
  )
}
