import { useState, type FormEvent } from 'react'
import { Link, Navigate, useLocation, useNavigate } from 'react-router-dom'
import { Button } from '../../components/ui/Button'
import { TextField } from '../../components/ui/Field'
import { FormError } from '../../components/ui/states'
import { usePageTitle } from '../../lib/usePageTitle'
import { useSession } from '../../lib/session'
import { login, register } from './api'

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

/** Only paths inside the workspace, so a crafted link can't send someone elsewhere after signing in. */
function useDestination() {
  const from = (useLocation().state as { from?: unknown } | null)?.from
  return typeof from === 'string' && from.startsWith('/app') ? from : '/app'
}

function useAuthForm(submit: () => Promise<unknown>, validate: () => Record<string, string>) {
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [error, setError] = useState<unknown>(null)
  const [busy, setBusy] = useState(false)
  const onSubmit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    const form = event.currentTarget
    const found = validate()
    setErrors(found)
    setError(null)
    if (Object.keys(found).length) {
      form.querySelector<HTMLInputElement>(`[name="${Object.keys(found)[0]}"]`)?.focus()
      return
    }
    setBusy(true)
    try {
      await submit()
    } catch (failure) {
      setError(failure)
      setBusy(false)
    }
  }
  return { errors, error, busy, onSubmit }
}

export function LoginPage() {
  usePageTitle('Sign in')
  const navigate = useNavigate()
  const destination = useDestination()
  const session = useSession()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const form = useAuthForm(
    async () => {
      await login(email.trim(), password)
      navigate(destination, { replace: true })
    },
    () => ({
      ...(!EMAIL.test(email.trim()) && { email: 'Enter your email address.' }),
      ...(!password && { password: 'Enter your password.' }),
    }),
  )
  if (session.status === 'active' && !form.busy) return <Navigate to={destination} replace />
  return (
    <>
      <h1 className="text-title">Welcome back</h1>
      <p className="mt-1 text-ink-muted">Pick up where you left off.</p>
      <form noValidate onSubmit={form.onSubmit} className="mt-7 grid gap-4">
        <FormError error={form.error} />
        <TextField label="Email" name="email" type="email" autoComplete="email" value={email} onValue={setEmail} error={form.errors.email} />
        <TextField label="Password" name="password" type="password" autoComplete="current-password" value={password} onValue={setPassword} error={form.errors.password} />
        <Button type="submit" variant="primary" size="lg" busy={form.busy}>
          Sign in
        </Button>
      </form>
      <p className="mt-6">
        New to CrewMate?{' '}
        <Link to="/register" className="font-medium text-link underline underline-offset-4">
          Create an account
        </Link>
      </p>
    </>
  )
}

export function RegisterPage() {
  usePageTitle('Create an account')
  const navigate = useNavigate()
  const session = useSession()
  const [name, setName] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const form = useAuthForm(
    async () => {
      await register(name.trim(), email.trim(), password)
      navigate('/app', { replace: true })
    },
    () => ({
      ...(!name.trim() ? { name: 'Tell us what to call you.' } : name.trim().length > 100 && { name: 'Use 100 characters or fewer.' }),
      ...(!EMAIL.test(email.trim()) && { email: 'Enter a valid email address.' }),
      // 72 bytes is the most the backend's password hashing accepts.
      ...(password.length < 8
        ? { password: 'Use at least 8 characters.' }
        : new TextEncoder().encode(password).length > 72 && { password: 'Use a shorter password, up to 72 characters.' }),
    }),
  )
  if (session.status === 'active' && !form.busy) return <Navigate to="/app" replace />
  return (
    <>
      <h1 className="text-title">Give your ideas a home</h1>
      <p className="mt-1 text-ink-muted">You don’t need a brand or a channel to start.</p>
      <form noValidate onSubmit={form.onSubmit} className="mt-7 grid gap-4">
        <FormError error={form.error} />
        <TextField label="Your name" name="name" autoComplete="name" value={name} onValue={setName} error={form.errors.name} />
        <TextField label="Email" name="email" type="email" autoComplete="email" value={email} onValue={setEmail} error={form.errors.email} />
        <TextField label="Password" name="password" type="password" autoComplete="new-password" hint="At least 8 characters" value={password} onValue={setPassword} error={form.errors.password} />
        <Button type="submit" variant="primary" size="lg" busy={form.busy}>
          Create account
        </Button>
      </form>
      <p className="mt-6">
        Already have an account?{' '}
        <Link to="/login" className="font-medium text-link underline underline-offset-4">
          Sign in
        </Link>
      </p>
    </>
  )
}
