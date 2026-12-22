import { useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { Button } from '../../components/ui/Button'
import { Dialog, ConfirmButton } from '../../components/ui/Dialog'
import { TextField } from '../../components/ui/Field'
import { FormError } from '../../components/ui/states'
import { toApiError } from '../../lib/apiError'
import { useSession } from '../../lib/session'
import { login, signOut } from './api'

/** Sessions last 15 minutes. This asks for the password over the current page, which stays as it was. */
export function ReauthDialog() {
  const { status, user } = useSession()
  const client = useQueryClient()
  const navigate = useNavigate()
  const [password, setPassword] = useState('')
  const [error, setError] = useState<unknown>(null)
  const [busy, setBusy] = useState(false)
  if (status !== 'expired' || !user) return null

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    // The dialog is portalled, but React still bubbles its submit to any form around it.
    event.stopPropagation()
    if (!password) return
    setBusy(true)
    setError(null)
    try {
      await login(user.email, password)
      setPassword('')
      await client.invalidateQueries()
    } catch (failure) {
      setError(failure)
      if (toApiError(failure).status === 401) setPassword('')
    } finally {
      setBusy(false)
    }
  }

  return (
    <Dialog
      open
      title="Sign in to keep going"
      description={<>For your security, sessions end after a short while. What you were writing is still here, {user.name.split(' ')[0]}.</>}
    >
      <form onSubmit={submit} className="grid gap-4">
        <FormError error={error} />
        <input type="email" name="email" autoComplete="username" value={user.email} readOnly hidden />
        <TextField label={`Password for ${user.email}`} name="password" type="password" autoComplete="current-password" autoFocus value={password} onValue={setPassword} />
        <Button type="submit" variant="primary" busy={busy}>
          Continue
        </Button>
        <ConfirmButton
          trigger={(open) => (
            <Button variant="quiet" onClick={open}>
              Sign out instead
            </Button>
          )}
          title="Sign out and discard drafts?"
          description="Unsaved drafts are kept only in this browser and are removed when you sign out."
          confirmLabel="Sign out"
          onConfirm={async () => {
            signOut()
            navigate('/login', { replace: true })
          }}
        />
      </form>
    </Dialog>
  )
}
