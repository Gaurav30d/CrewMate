import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { describe, expect, it, vi } from 'vitest'
import { chapters } from './chapters'
import LandingPage from './LandingPage'

describe('landing page with reduced motion', () => {
  it('tells the whole story in normal page flow, without the pinned stage', () => {
    // A large screen that would otherwise get the scroll-driven version.
    vi.spyOn(window, 'matchMedia').mockImplementation((query) => ({ matches: true, media: query, addEventListener: vi.fn(), removeEventListener: vi.fn(), addListener: vi.fn(), removeListener: vi.fn() }) as never)
    vi.stubGlobal('IntersectionObserver', class { observe() {} unobserve() {} disconnect() {} })
    render(
      <MemoryRouter>
        <LandingPage />
      </MemoryRouter>,
    )
    chapters.forEach(({ title }) => expect(screen.getByRole('heading', { name: title })).toBeTruthy())
    expect(screen.queryByRole('region', { name: 'How CrewMate works' })).toBeNull()
    expect(screen.getAllByRole('link', { name: 'Get started' }).map((link) => link.getAttribute('href'))).toEqual(['/register', '/register'])
  })
})
