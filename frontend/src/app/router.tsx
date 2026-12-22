import { lazy, Suspense } from 'react'
import { createBrowserRouter, Navigate, useParams } from 'react-router-dom'
import { RequireAuth } from '../features/auth/RequireAuth'
import AuthLayout from '../layouts/AuthLayout'
import { LoginPage, RegisterPage } from '../features/auth/AuthForms'
import { NotFoundPage, RouteErrorPage } from './RouteErrorPage'

/* Each area loads on demand, so the landing animation never reaches the workspace and the reverse. */
const LandingPage = lazy(() => import('../features/landing/LandingPage'))
const WorkspaceLayout = lazy(() => import('../layouts/WorkspaceLayout'))
const OverviewPage = lazy(() => import('../features/dashboard/OverviewPage'))
const IdeaVaultPage = lazy(() => import('../features/ideas/IdeaVaultPage'))
const StudioPage = lazy(() => import('../features/studio/StudioPage'))
const LibraryPage = lazy(() => import('../features/library/LibraryPage'))
const LibraryItemPage = lazy(() => import('../features/library/LibraryItemPage'))
const RepurposedPage = lazy(() => import('../features/library/RepurposedPage'))
const CalendarPage = lazy(() => import('../features/calendar/CalendarPage'))
const TasksPage = lazy(() => import('../features/tasks/TasksPage'))
const AnalyticsPage = lazy(() => import('../features/analytics/AnalyticsPage'))
const VideoPage = lazy(() => import('../features/analytics/VideoPage'))
const CoachPage = lazy(() => import('../features/analytics/CoachPage'))
const BrandBrainPage = lazy(() => import('../features/brand-brain/BrandBrainPage'))
const ProfilePage = lazy(() => import('../features/profile/ProfilePage'))
const SettingsPage = lazy(() => import('../features/settings/SettingsPage'))
const NotificationsPage = lazy(() => import('../features/notifications/NotificationsPage'))

/** Remounts when the record changes, so one item's form state never leaks into the next. */
function Keyed({ page: Page }: { page: React.ComponentType }) {
  const params = useParams()
  return <Page key={params.id ?? params.videoId ?? params.tool} />
}

export const router = createBrowserRouter([
  {
    errorElement: <RouteErrorPage />,
    children: [
      { path: '/', element: <Suspense fallback={<div className="min-h-dvh bg-paper" />}><LandingPage /></Suspense> },
      { element: <AuthLayout />, children: [{ path: '/login', element: <LoginPage /> }, { path: '/register', element: <RegisterPage /> }] },
      {
        path: '/app',
        element: <RequireAuth />,
        children: [
          {
            element: <Suspense fallback={null}><WorkspaceLayout /></Suspense>,
            children: [
              {
                errorElement: <RouteErrorPage inside />,
                children: [
                  { index: true, element: <OverviewPage /> },
                  { path: 'ideas/:id?', element: <IdeaVaultPage /> },
                  { path: 'studio', element: <Navigate to="/app/studio/ideas" replace /> },
                  { path: 'studio/:tool', element: <StudioPage /> },
                  { path: 'library', element: <LibraryPage /> },
                  { path: 'library/repurposed/:id', element: <Keyed page={RepurposedPage} /> },
                  { path: 'library/:id', element: <Keyed page={LibraryItemPage} /> },
                  { path: 'calendar/:id?', element: <CalendarPage /> },
                  { path: 'tasks/:id?', element: <TasksPage /> },
                  { path: 'analytics', element: <AnalyticsPage /> },
                  { path: 'analytics/coach', element: <CoachPage /> },
                  { path: 'analytics/videos/:videoId', element: <Keyed page={VideoPage} /> },
                  { path: 'brand-brain', element: <BrandBrainPage /> },
                  { path: 'profile', element: <ProfilePage /> },
                  { path: 'settings', element: <SettingsPage /> },
                  { path: 'notifications', element: <NotificationsPage /> },
                  { path: '*', element: <NotFoundPage /> },
                ],
              },
            ],
          },
        ],
      },
      { path: '*', element: <NotFoundPage /> },
    ],
  },
])
