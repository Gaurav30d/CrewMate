import { useQueryClient } from '@tanstack/react-query'
import { Ellipsis } from 'lucide-react'
import { useEffect, useRef, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { Page, Section } from '../../components/layout/Page'
import { Button, IconButton } from '../../components/ui/Button'
import { Dialog } from '../../components/ui/Dialog'
import { Checkbox, Select, TextArea, TextField } from '../../components/ui/Field'
import { GenerationStatus } from '../../components/ui/GenerationStatus'
import { Menu } from '../../components/ui/Menu'
import { EmptyState, ErrorState, FormError, Skeleton } from '../../components/ui/states'
import { StatusMark } from '../../components/ui/StatusMark'
import { toast, toastError } from '../../components/ui/toast'
import { formatDate } from '../../lib/dates'
import { useGeneration } from '../../lib/generation'
import { useAccounts } from '../analytics/api'
import { analyzeBrandBrain, ATTRIBUTE_LIMITS, attributeTypeLabel, attributeTypes, confidenceLabel, useBrandBrain, useBrandBrainMutations, type AnalyzeResponse, type Attribute, type AttributeType } from './api'

function AttributeDialog({ attribute, onClose }: { attribute?: Attribute; onClose: () => void }) {
  const { review, add } = useBrandBrainMutations()
  const [type, setType] = useState<AttributeType>(attribute?.attributeType ?? 'TONE_STYLE')
  const [label, setLabel] = useState(attribute?.label ?? '')
  const [description, setDescription] = useState(attribute?.description ?? '')
  const [hypothesis, setHypothesis] = useState(attribute?.hypothesis ?? false)
  const [touched, setTouched] = useState(false)
  const mutation = attribute ? review : add
  const submit = async (event: FormEvent) => {
    event.preventDefault()
    setTouched(true)
    if (!label.trim()) return
    try {
      if (attribute) await review.mutateAsync({ id: attribute.id, body: { action: 'EDIT', label: label.trim(), description: description.trim(), hypothesis } })
      else await add.mutateAsync({ attributeType: type, label: label.trim(), description: description.trim() || null, hypothesis })
      toast(attribute ? 'Trait updated' : 'Trait added')
      onClose()
    } catch {
      // Shown in the form.
    }
  }
  return (
    <Dialog open onClose={onClose} title={attribute ? 'Edit trait' : 'Add a trait'}>
      <form onSubmit={submit} className="grid gap-4">
        <FormError error={mutation.error} />
        {!attribute && <Select label="Type" value={type} onValue={setType} options={attributeTypes} />}
        <TextField label="In a few words" maxLength={ATTRIBUTE_LIMITS.label} limit={ATTRIBUTE_LIMITS.label} value={label} onValue={setLabel} error={touched && !label.trim() ? 'Name the trait.' : null} autoFocus />
        <TextArea label="More detail" optional maxLength={ATTRIBUTE_LIMITS.description} limit={ATTRIBUTE_LIMITS.description} value={description} onValue={setDescription} />
        <Checkbox label="I’m not sure about this yet" hint="Treated as a guess rather than a fact." checked={hypothesis} onChange={(e) => setHypothesis(e.target.checked)} />
        <Button type="submit" variant="primary" busy={mutation.isPending} className="justify-self-start">
          {attribute ? 'Save and accept' : 'Add trait'}
        </Button>
      </form>
    </Dialog>
  )
}

function AnalyzeChannel({ analyzedBefore }: { analyzedBefore: boolean }) {
  const accounts = useAccounts()
  const client = useQueryClient()
  const generation = useGeneration<AnalyzeResponse>('brand-brain')
  const account = accounts.data?.find((a) => a.connectionStatus === 'ACTIVE')
  const { stored } = generation
  // The analysis is saved by the backend, so the page only has to be told when one finished here.
  const seen = useRef(stored)
  useEffect(() => {
    if (stored && stored !== seen.current) void client.invalidateQueries({ queryKey: ['brand-brain'] })
    seen.current = stored
  }, [stored, client])

  if (accounts.isPending) return null
  if (!account) {
    return (
      <p className="text-ink-muted">
        Connect YouTube in{' '}
        <Link to="/app/settings" className="text-link underline underline-offset-4">
          Settings
        </Link>{' '}
        and CrewMate can suggest traits from the titles and descriptions of your recent videos.
      </p>
    )
  }
  return (
    <div>
      <GenerationStatus {...generation} doing={`Reading recent videos from ${account.externalAccountName}`} />
      {stored && !generation.running && (
        <p className="mb-3">
          {stored.result.analysisPerformed ? `Read ${stored.result.videosAnalyzedCount} videos and suggested ${stored.result.attributesGeneratedCount} traits to review.` : 'Nothing has changed on your channel since the last look.'}{' '}
          <button type="button" className="text-link underline" onClick={generation.clear}>
            Dismiss
          </button>
        </p>
      )}
      {!generation.running && (
        <Button onClick={() => generation.run(account.externalAccountName, (signal) => analyzeBrandBrain({ accountId: account.accountId, includeUnlisted: false, forceRefresh: false }, signal))}>
          {analyzedBefore ? 'Look at my channel again' : 'Learn from my channel'}
        </Button>
      )}
    </div>
  )
}

export default function BrandBrainPage() {
  const { data, error, isPending, refetch } = useBrandBrain()
  const { review } = useBrandBrainMutations()
  const [editing, setEditing] = useState<Attribute | 'new' | null>(null)
  const act = async (attribute: Attribute, action: 'ACCEPT' | 'REJECT') => {
    try {
      await review.mutateAsync({ id: attribute.id, body: { action } })
      toast(action === 'ACCEPT' ? 'Accepted' : 'Rejected. It won’t be used.')
    } catch (failure) {
      toastError(failure)
    }
  }
  const pendingFor = (a: Attribute, action: string) => review.isPending && review.variables?.id === a.id && review.variables.body.action === action
  const empty = data && !data.pendingAttributes.length && !data.activeAttributes.length && !data.rejectedAttributes.length

  return (
    <Page title="Brand Brain" intro="What CrewMate knows about your style. AI Studio uses only the traits you’ve accepted." actions={<Button onClick={() => setEditing('new')}>Add a trait</Button>}>
      {isPending ? (
        <Skeleton rows={6} />
      ) : error && !data ? (
        <ErrorState error={error} what="your Brand Brain" onRetry={() => void refetch()} />
      ) : (
        data && (
          <>
            <div className="mb-8">
              {data.analysisSummary && <p className="mb-2 max-w-prose text-read">{data.analysisSummary}</p>}
              {data.lastAnalyzedAt && (
                <p className="mb-4 text-small text-ink-muted">
                  From {data.analyzedVideos.length} videos on {data.channelName}, {formatDate(data.lastAnalyzedAt)}
                </p>
              )}
              <AnalyzeChannel analyzedBefore={!!data.lastAnalyzedAt} />
            </div>
            {empty && (
              <EmptyState title="A blank page, for now" note="what makes it yours?" action={<Button variant="primary" onClick={() => setEditing('new')}>Add your first trait</Button>}>
                Add things you know about your content: a phrase you use, a format you love, a topic you’ve covered enough.
              </EmptyState>
            )}
            {data.pendingAttributes.length > 0 && (
              <Section title="To review" aside={data.pendingAttributes.length}>
                <ul>
                  {data.pendingAttributes.map((a) => (
                    <li key={a.id} className="flex gap-3 border-b border-line py-4">
                      <StatusMark mark="loose" className="mt-0.5" />
                      <div className="min-w-0 flex-1">
                        <p className="font-medium">{a.label}</p>
                        {a.description && <p>{a.description}</p>}
                        <p className="mt-1 text-small text-ink-muted">
                          {[attributeTypeLabel(a.attributeType), confidenceLabel[a.confidence], a.hypothesis && 'A guess'].filter(Boolean).join(' · ')}
                          {a.evidenceSummary && `. ${a.evidenceSummary}`}
                        </p>
                        <div className="mt-2.5 flex flex-wrap gap-2">
                          <Button size="sm" variant="primary" disabled={review.isPending} busy={pendingFor(a, 'ACCEPT')} onClick={() => void act(a, 'ACCEPT')}>
                            That’s me
                          </Button>
                          <Button size="sm" onClick={() => setEditing(a)}>
                            Edit
                          </Button>
                          <Button size="sm" variant="quiet" disabled={review.isPending} busy={pendingFor(a, 'REJECT')} onClick={() => void act(a, 'REJECT')}>
                            Not me
                          </Button>
                        </div>
                      </div>
                    </li>
                  ))}
                </ul>
              </Section>
            )}
            {attributeTypes.map(({ value, group }) => {
              const list = data.activeAttributes.filter((a) => a.attributeType === value)
              if (!list.length) return null
              return (
                <Section key={value} title={group}>
                  <ul>
                    {list.map((a) => (
                      <li key={a.id} className="flex items-start gap-3 border-b border-line py-3">
                        <StatusMark mark={a.hypothesis ? 'progress' : 'ready'} className="mt-0.5" />
                        <div className="min-w-0 flex-1">
                          <p className="font-medium">
                            {a.label}
                            {a.hypothesis && <span className="font-normal text-ink-muted"> (a guess)</span>}
                          </p>
                          {a.description && <p className="text-ink-muted">{a.description}</p>}
                        </div>
                        <Menu
                          trigger={
                            <IconButton label={`More for ${a.label}`}>
                              <Ellipsis />
                            </IconButton>
                          }
                          actions={[
                            { label: 'Edit', onSelect: () => setEditing(a) },
                            { label: 'Stop using it', onSelect: () => void act(a, 'REJECT') },
                          ]}
                        />
                      </li>
                    ))}
                  </ul>
                </Section>
              )
            })}
            {data.rejectedAttributes.length > 0 && (
              <details className="mt-9">
                <summary className="w-fit rounded-sm text-ink-muted">Not used ({data.rejectedAttributes.length})</summary>
                <ul>
                  {data.rejectedAttributes.map((a) => (
                    <li key={a.id} className="flex items-center gap-3 border-b border-line py-2 text-ink-muted">
                      <StatusMark mark="cancelled" />
                      <span className="min-w-0 flex-1">{a.label}</span>
                      <Button size="sm" variant="quiet" disabled={review.isPending} onClick={() => void act(a, 'ACCEPT')}>
                        Use it
                      </Button>
                    </li>
                  ))}
                </ul>
              </details>
            )}
          </>
        )
      )}
      {editing && <AttributeDialog attribute={editing === 'new' ? undefined : editing} onClose={() => setEditing(null)} />}
    </Page>
  )
}
