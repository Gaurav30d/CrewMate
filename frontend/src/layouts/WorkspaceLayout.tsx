import { Bell, CalendarDays, House, Lightbulb, Menu as MenuIcon, PanelLeftClose, PanelLeftOpen, PencilLine } from 'lucide-react'
import { Suspense, useState } from 'react'
import { NavLink, Outlet, useLocation } from 'react-router-dom'
import { CreateMenu } from '../components/navigation/CreateMenu'
import { Logo } from '../components/navigation/Logo'
import { navGroups, type NavItem } from '../components/navigation/nav'
import { IconButton } from '../components/ui/Button'
import { SidePanel } from '../components/ui/SidePanel'
import { Skeleton } from '../components/ui/states'
import { Toaster } from '../components/ui/Toaster'
import { ReauthDialog } from '../features/auth/ReauthDialog'
import { useUnreadCount } from '../features/notifications/api'
import { cx } from '../lib/cx'
import { useMediaQuery } from '../lib/useMediaQuery'

const COLLAPSE_KEY = 'crewmate.sidebar'

function NavRow({ item, compact, badge = 0 }: { item: NavItem; compact?: boolean; badge?: number }) {
  const Icon = item.icon
  return (
    <NavLink
      to={item.to}
      end={item.end}
      title={compact ? item.label : undefined}
      className={({ isActive }) =>
        cx(
          'relative flex h-9 items-center gap-3 rounded-md transition-colors pointer-coarse:h-11',
          compact ? 'justify-center' : 'px-2.5',
          isActive ? 'bg-sunk font-semibold' : 'text-ink-muted hover:bg-sunk/70 hover:text-ink',
        )
      }
    >
      <Icon className="size-[18px] shrink-0" aria-hidden="true" />
      <span className={compact ? 'sr-only' : 'truncate'}>{item.label}</span>
      {badge > 0 && (
        <span className={cx('rounded-full bg-action px-1.5 text-small font-semibold text-white', compact ? 'absolute top-0 right-0.5' : 'ml-auto')}>
          {badge > 99 ? '99+' : badge}
          <span className="sr-only"> unread</span>
        </span>
      )}
    </NavLink>
  )
}

function NavList({ compact, unread }: { compact?: boolean; unread: number }) {
  return (
    <nav aria-label="Workspace" className="grid gap-0.5">
      {navGroups.map((group, i) => (
        <div key={group.title ?? i} className="grid gap-0.5">
          {group.title && <p className={cx('pt-4 pb-1 text-small text-ink-muted', compact ? 'sr-only' : 'px-2.5')}>{group.title}</p>}
          {compact && group.title && <hr className="mx-2 my-2 border-line" />}
          {group.items.map((item) => (
            <NavRow key={item.to} item={item} compact={compact} />
          ))}
          {i === 0 && <NavRow item={{ to: '/app/notifications', label: 'Notifications', icon: Bell }} compact={compact} badge={unread} />}
        </div>
      ))}
    </nav>
  )
}

const tabs: NavItem[] = [
  { to: '/app', label: 'Today', icon: House, end: true },
  { to: '/app/ideas', label: 'Ideas', icon: Lightbulb },
  { to: '/app/studio', label: 'Studio', icon: PencilLine },
  { to: '/app/calendar', label: 'Calendar', icon: CalendarDays },
]

export default function WorkspaceLayout() {
  const location = useLocation()
  const tablet = useMediaQuery('(max-width: 1023px)')
  const [collapsed, setCollapsed] = useState(() => localStorage.getItem(COLLAPSE_KEY) === '1')
  const [moreAt, setMoreAt] = useState<string | null>(null)
  const unread = useUnreadCount().data ?? 0
  const compact = tablet || collapsed
  // Open only on the page it was opened from, so following a link closes it.
  const more = moreAt === location.pathname

  const toggle = () => {
    localStorage.setItem(COLLAPSE_KEY, collapsed ? '0' : '1')
    setCollapsed(!collapsed)
  }

  return (
    <div className="flex min-h-dvh">
      <a href="#main" className="sr-only z-50 rounded-md bg-ink px-4 py-2 text-white focus:not-sr-only focus:fixed focus:top-3 focus:left-3">
        Skip to content
      </a>
      <aside
        className={cx(
          'sticky top-0 hidden h-dvh shrink-0 flex-col gap-4 overflow-y-auto border-r border-line bg-paper py-5 sm:flex',
          compact ? 'w-[60px] px-2.5' : 'w-[232px] px-3',
        )}
      >
        <NavLink to="/app" end className={compact ? 'mx-auto' : 'px-2'} aria-label="CrewMate overview">
          <Logo compact={compact} />
        </NavLink>
        <CreateMenu compact={compact} />
        <NavList compact={compact} unread={unread} />
        {!tablet && (
          <IconButton label={collapsed ? 'Expand sidebar' : 'Collapse sidebar'} className={cx('mt-auto', compact && 'mx-auto')} onClick={toggle}>
            {collapsed ? <PanelLeftOpen /> : <PanelLeftClose />}
          </IconButton>
        )}
      </aside>

      <Suspense
        fallback={
          <div className="flex-1 px-4 pt-10 sm:px-12">
            <Skeleton />
          </div>
        }
      >
        <Outlet />
      </Suspense>

      <nav aria-label="Main" className="fixed inset-x-0 bottom-0 z-30 grid grid-cols-5 border-t border-line bg-paper pb-[env(safe-area-inset-bottom)] sm:hidden">
        {tabs.map((tab) => (
          <NavLink key={tab.to} to={tab.to} end={tab.end} className={({ isActive }) => cx('grid min-h-14 place-content-center justify-items-center gap-0.5 text-small', isActive ? 'font-semibold' : 'text-ink-muted')}>
            <tab.icon className="size-5" aria-hidden="true" />
            {tab.label}
          </NavLink>
        ))}
        <button type="button" onClick={() => setMoreAt(location.pathname)} className="relative grid min-h-14 place-content-center justify-items-center gap-0.5 text-small text-ink-muted">
          <MenuIcon className="size-5" aria-hidden="true" />
          More
          {unread > 0 && (
            <span className="absolute top-2 left-[58%] size-2.5 rounded-full bg-action">
              <span className="sr-only">Unread notifications</span>
            </span>
          )}
        </button>
      </nav>
      {more && (
        <SidePanel title="All of CrewMate" onClose={() => setMoreAt(null)}>
          <div className="mb-4 grid">
            <CreateMenu />
          </div>
          <NavList unread={unread} />
        </SidePanel>
      )}
      <Toaster />
      <ReauthDialog />
    </div>
  )
}
