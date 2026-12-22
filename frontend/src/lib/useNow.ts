import { useEffect, useState } from 'react'

/** The current time, refreshed so that "overdue" and "today" stay true on a page left open. */
export function useNow(everyMs = 60_000) {
  const [now, setNow] = useState(() => new Date())
  useEffect(() => {
    const timer = setInterval(() => setNow(new Date()), everyMs)
    return () => clearInterval(timer)
  }, [everyMs])
  return now
}
