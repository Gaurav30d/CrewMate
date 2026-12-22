import { QueryClientProvider, QueryClient } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { AxiosError, type InternalAxiosRequestConfig } from 'axios'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { http } from '../../lib/http'
import { endSession, expireSession, getSession, startSession } from '../../lib/session'
import { useDraft } from '../../lib/drafts'
import { ReauthDialog } from './ReauthDialog'

const user = { id: 'ana', name: 'Ana', email: 'ana@example.test' } as never
const saved = { text: '' }
function Notes() {
  const draft = useDraft('notes', saved)
  return <textarea aria-label="Notes" value={draft.value.text} onChange={(e) => draft.update({ text: e.target.value })} />
}

const original = http.defaults.adapter
afterEach(() => {
  http.defaults.adapter = original
  endSession()
})

const reply = (config: InternalAxiosRequestConfig, status: number, data: unknown) => {
  const response = { status, data, statusText: '', headers: {}, config }
  return status < 400 ? Promise.resolve(response) : Promise.reject(new AxiosError('failed', String(status), config, null, response as never))
}

describe('an expired session', () => {
  it('asks for the password, explains a wrong one, and gives the work back', async () => {
    const adapter = vi.fn((config: InternalAxiosRequestConfig) =>
      String(config.data).includes('right') ? reply(config, 200, { accessToken: 'new', tokenType: 'Bearer', expiresIn: 900, user }) : reply(config, 401, { message: 'Invalid email or password' }),
    )
    http.defaults.adapter = adapter
    startSession(user, 'old', 900)
    render(
      <QueryClientProvider client={new QueryClient()}>
        <MemoryRouter>
          <Notes />
          <ReauthDialog />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    const person = userEvent.setup()
    await person.type(screen.getByLabelText('Notes'), 'Do not lose me')
    await waitFor(() => expireSession())
    const password = await screen.findByLabelText(/^Password/)
    await person.type(password, 'wrong{Enter}')
    expect(await screen.findByText(/Invalid email or password|doesn’t match|incorrect/i)).toBeTruthy()
    await person.clear(password)
    await person.type(password, 'right{Enter}')
    await waitFor(() => expect(getSession()).toMatchObject({ status: 'active', token: 'new' }))
    expect((screen.getByLabelText('Notes') as HTMLTextAreaElement).value).toBe('Do not lose me')
  })
})
