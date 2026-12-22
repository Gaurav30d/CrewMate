import { Brain, CalendarDays, ChartLine, House, Library, Lightbulb, ListChecks, PencilLine, Settings, UserRound, type LucideIcon } from 'lucide-react'

export interface NavItem {
  to: string
  label: string
  icon: LucideIcon
  end?: boolean
}

export const navGroups: { title?: string; items: NavItem[] }[] = [
  { items: [{ to: '/app', label: 'Overview', icon: House, end: true }] },
  {
    title: 'Make',
    items: [
      { to: '/app/ideas', label: 'Idea Vault', icon: Lightbulb },
      { to: '/app/studio', label: 'AI Studio', icon: PencilLine },
      { to: '/app/library', label: 'Content Library', icon: Library },
    ],
  },
  {
    title: 'Plan',
    items: [
      { to: '/app/calendar', label: 'Calendar', icon: CalendarDays },
      { to: '/app/tasks', label: 'Tasks', icon: ListChecks },
    ],
  },
  {
    title: 'Learn',
    items: [
      { to: '/app/analytics', label: 'Analytics', icon: ChartLine },
      { to: '/app/brand-brain', label: 'Brand Brain', icon: Brain },
    ],
  },
  {
    title: 'You',
    items: [
      { to: '/app/profile', label: 'Creator Profile', icon: UserRound },
      { to: '/app/settings', label: 'Settings', icon: Settings },
    ],
  },
]
