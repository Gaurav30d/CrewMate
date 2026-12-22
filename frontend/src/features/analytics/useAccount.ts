import { useSearchParams } from 'react-router-dom'
import { useAccounts } from './api'

/** Picks the account from the address, or the first that works. */
export function useAccount() {
  const query = useAccounts()
  const [params, setParams] = useSearchParams()
  const accounts = query.data ?? []
  const account = accounts.find((a) => a.accountId === params.get('account')) ?? accounts.find((a) => a.connectionStatus === 'ACTIVE') ?? accounts[0]
  const select = (id: string) =>
    setParams((previous) => {
      const next = new URLSearchParams(previous)
      next.set('account', id)
      return next
    })
  return { query, accounts, account, select }
}
