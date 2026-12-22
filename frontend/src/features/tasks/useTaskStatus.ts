import { toast, toastError } from '../../components/ui/toast'
import { useTaskMutations, type Task, type TaskStatus } from './api'

export function useTaskStatus() {
  const { setStatus } = useTaskMutations()
  const change = async (task: Task, status: TaskStatus) => {
    try {
      await setStatus.mutateAsync({ id: task.id, status })
      const undo = { label: 'Undo', run: () => void setStatus.mutateAsync({ id: task.id, status: task.status }).catch(toastError) }
      toast(status === 'COMPLETED' ? 'Task completed' : status === 'IN_PROGRESS' ? 'Task in progress' : 'Moved back to to do', undo)
    } catch (error) {
      toastError(error)
    }
  }
  return { change, pending: setStatus.isPending ? setStatus.variables : undefined }
}
