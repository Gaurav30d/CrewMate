import { CalendarPlus, Lightbulb, ListPlus, Plus } from 'lucide-react'
import { useNavigate } from 'react-router-dom'
import { Button } from '../ui/Button'
import { Menu } from '../ui/Menu'

export function CreateMenu({ compact }: { compact?: boolean }) {
  const navigate = useNavigate()
  return (
    <Menu
      align="start"
      trigger={
        <Button variant="primary" className={compact ? 'w-10 px-0' : 'w-full'} aria-label="Create">
          <Plus /> {!compact && 'Create'}
        </Button>
      }
      actions={[
        { label: 'New idea', icon: <Lightbulb />, onSelect: () => navigate('/app/ideas?new=1') },
        { label: 'New task', icon: <ListPlus />, onSelect: () => navigate('/app/tasks?new=1') },
        { label: 'Schedule content', icon: <CalendarPlus />, onSelect: () => navigate('/app/calendar?new=1') },
      ]}
    />
  )
}
