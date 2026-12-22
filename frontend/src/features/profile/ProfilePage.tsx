import { X } from 'lucide-react'
import { useMemo, useState, type FormEvent } from 'react'
import { Page } from '../../components/layout/Page'
import { Button } from '../../components/ui/Button'
import { DraftNotice } from '../../components/ui/DraftNotice'
import { Field, TextArea, TextField } from '../../components/ui/Field'
import { ErrorState, FormError, Skeleton } from '../../components/ui/states'
import { toast } from '../../components/ui/toast'
import { useDraft } from '../../lib/drafts'
import { PROFILE_LIMITS, useProfile, useSaveProfile, type Profile } from './api'

function PillarInput({ value, onValue, error }: { value: string[]; onValue: (value: string[]) => void; error?: string | null }) {
  const [text, setText] = useState('')
  const full = value.length >= PROFILE_LIMITS.pillars
  const add = () => {
    const pillar = text.trim()
    if (!pillar || full) return
    if (!value.some((p) => p.toLowerCase() === pillar.toLowerCase())) onValue([...value, pillar])
    setText('')
  }
  return (
    <Field label="What you talk about" error={error} hint={full ? 'Ten is the most you can add.' : 'Add 1 to 10 topics you return to. Press Enter after each.'}>
      {(ids) => (
        <>
          {value.length > 0 && (
            <ul className="mb-2 flex flex-wrap gap-2">
              {value.map((pillar) => (
                <li key={pillar} className="inline-flex max-w-full items-center rounded-sm bg-mustard-soft pl-2.5">
                  <span className="truncate py-1">{pillar}</span>
                  <button type="button" aria-label={`Remove ${pillar}`} onClick={() => onValue(value.filter((p) => p !== pillar))} className="grid size-8 shrink-0 place-items-center pointer-coarse:size-11">
                    <X className="size-3.5" />
                  </button>
                </li>
              ))}
            </ul>
          )}
          <div className="flex gap-2">
            <input
              {...ids}
              className="field"
              disabled={full}
              maxLength={PROFILE_LIMITS.pillar}
              value={text}
              onChange={(e) => setText(e.target.value)}
              onKeyDown={(e) => {
                if (e.key !== 'Enter' || e.nativeEvent.isComposing) return
                e.preventDefault()
                add()
              }}
            />
            <Button className="h-11" onClick={add} disabled={!text.trim() || full}>
              Add
            </Button>
          </div>
        </>
      )}
    </Field>
  )
}

function ProfileForm({ profile }: { profile: Profile | null }) {
  const saved = useMemo(
    () => ({
      bio: profile?.bio ?? '',
      niche: profile?.niche ?? '',
      language: profile?.language ?? 'English',
      targetAudience: profile?.targetAudience ?? '',
      contentPillars: profile?.contentPillars ?? [],
      brandVoice: profile?.brandVoice ?? '',
      brandPreferences: profile?.brandPreferences ?? '',
    }),
    [profile],
  )
  const draft = useDraft('profile', saved)
  const { value, update } = draft
  const [touched, setTouched] = useState(false)
  const save = useSaveProfile()
  const need = (text: string, message: string) => (touched && !text.trim() ? message : null)

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    setTouched(true)
    if (![value.niche, value.language, value.targetAudience, value.brandVoice].every((v) => v.trim()) || !value.contentPillars.length) return
    try {
      await save.mutateAsync({ ...value, bio: value.bio.trim() || null, brandPreferences: value.brandPreferences.trim() || null })
      draft.reset(value)
      toast('Profile saved')
    } catch {
      // Shown in the form.
    }
  }

  return (
    <form noValidate onSubmit={submit} className="grid gap-6">
      <DraftNotice show={draft.restored} onDiscard={() => draft.reset()} />
      <TextField label="Your niche" placeholder="For example, slow budget home cooking" maxLength={PROFILE_LIMITS.niche} limit={PROFILE_LIMITS.niche} value={value.niche} onValue={(niche) => update({ niche })} error={need(value.niche, 'Say what your content is about.')} />
      <TextArea label="Who it’s for" rows={2} placeholder="For example, people cooking for one after work" maxLength={PROFILE_LIMITS.targetAudience} limit={PROFILE_LIMITS.targetAudience} value={value.targetAudience} onValue={(targetAudience) => update({ targetAudience })} error={need(value.targetAudience, 'Describe who you make it for.')} />
      <PillarInput value={value.contentPillars} onValue={(contentPillars) => update({ contentPillars })} error={touched && !value.contentPillars.length ? 'Add at least one topic.' : null} />
      <TextArea label="How you sound" rows={3} placeholder="For example, warm and plain, a bit dry, never shouty" maxLength={PROFILE_LIMITS.brandVoice} limit={PROFILE_LIMITS.brandVoice} value={value.brandVoice} onValue={(brandVoice) => update({ brandVoice })} error={need(value.brandVoice, 'A few words are enough.')} />
      <TextField label="Language you create in" maxLength={PROFILE_LIMITS.language} value={value.language} onValue={(language) => update({ language })} error={need(value.language, 'Add a language.')} />
      <TextArea label="About you" optional maxLength={PROFILE_LIMITS.bio} limit={PROFILE_LIMITS.bio} value={value.bio} onValue={(bio) => update({ bio })} />
      <TextArea label="Working with brands" optional hint="What you will and won’t promote, for example." maxLength={PROFILE_LIMITS.brandPreferences} limit={PROFILE_LIMITS.brandPreferences} value={value.brandPreferences} onValue={(brandPreferences) => update({ brandPreferences })} />
      <FormError error={save.error} />
      <Button type="submit" variant="primary" className="justify-self-start" busy={save.isPending} disabled={!!profile && !draft.dirty}>
        {profile ? 'Save changes' : 'Save profile'}
      </Button>
    </form>
  )
}

export default function ProfilePage() {
  const { data, error, refetch } = useProfile()
  return (
    <Page title="Creator Profile" width="read" intro="AI Studio uses this to suggest things that sound like you. You don’t need a brand to fill it in.">
      {data !== undefined ? <ProfileForm profile={data} /> : error ? <ErrorState error={error} what="your profile" onRetry={() => void refetch()} /> : <Skeleton />}
    </Page>
  )
}
