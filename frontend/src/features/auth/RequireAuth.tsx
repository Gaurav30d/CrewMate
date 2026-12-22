import { Navigate, Outlet, useLocation } from 'react-router-dom'
import { useSession } from '../../lib/session'

/** An expired session may stay: ReauthDialog covers the page. Only strangers are sent to sign in. */
export function RequireAuth() {
  const { status } = useSession()
  const location = useLocation()
  if (status === 'anonymous') return <Navigate to="/login" replace state={{ from: location.pathname + location.search }} />
  return <Outlet />
}
