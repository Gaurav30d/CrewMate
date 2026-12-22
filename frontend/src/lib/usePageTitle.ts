import { useEffect } from 'react'

export function usePageTitle(title: string) {
  useEffect(() => {
    document.title = title === 'CrewMate' ? title : `${title} · CrewMate`
  }, [title])
}
