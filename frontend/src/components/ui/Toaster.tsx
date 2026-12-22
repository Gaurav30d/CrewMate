import { X } from 'lucide-react'
import { AnimatePresence, motion } from 'motion/react'
import { useEffect, useState, useSyncExternalStore } from 'react'
import { cx } from '../../lib/cx'
import { toastStore, type ToastItem } from './toast'

function ToastRow({ item }: { item: ToastItem }) {
  const [held, setHeld] = useState(false)
  useEffect(() => {
    if (held) return
    const timer = setTimeout(() => toastStore.dismiss(item.id), item.tone === 'error' ? 9000 : 6000)
    return () => clearTimeout(timer)
  }, [held, item])
  return (
    <motion.div
      layout
      initial={{ opacity: 0, y: 12 }}
      animate={{ opacity: 1, y: 0 }}
      exit={{ opacity: 0 }}
      transition={{ duration: 0.2 }}
      onMouseEnter={() => setHeld(true)}
      onMouseLeave={() => setHeld(false)}
      onFocus={() => setHeld(true)}
      onBlur={() => setHeld(false)}
      className={cx('pointer-events-auto flex items-center gap-3 rounded-md py-2 pr-2 pl-4 text-white shadow-float', item.tone === 'error' ? 'bg-danger' : 'bg-ink')}
    >
      <span className="py-1">{item.message}</span>
      {item.action && (
        <button
          type="button"
          className="min-h-8 rounded-sm px-2 font-semibold text-mustard hover:underline pointer-coarse:min-h-11"
          onClick={() => {
            item.action?.run()
            toastStore.dismiss(item.id)
          }}
        >
          {item.action.label}
        </button>
      )}
      <button type="button" aria-label="Dismiss" className="grid size-8 place-items-center rounded-sm hover:bg-white/15 pointer-coarse:size-11" onClick={() => toastStore.dismiss(item.id)}>
        <X className="size-4" />
      </button>
    </motion.div>
  )
}

export function Toaster() {
  const items = useSyncExternalStore(toastStore.subscribe, toastStore.get)
  return (
    <div role="status" aria-live="polite" className="pointer-events-none fixed inset-x-4 bottom-20 z-[60] flex flex-col items-center gap-2 lg:bottom-6">
      <AnimatePresence>
        {items.map((item) => (
          <ToastRow key={item.id} item={item} />
        ))}
      </AnimatePresence>
    </div>
  )
}
