import { Link, Outlet } from 'react-router-dom'
import { Arrow } from '../components/doodles/Doodles'
import { Thread } from '../components/doodles/Thread'
import { Logo } from '../components/navigation/Logo'

export default function AuthLayout() {
  return (
    <div className="grid min-h-dvh lg:grid-cols-[minmax(0,1fr)_minmax(0,1.1fr)]">
      <main className="flex flex-col px-5 py-6 sm:px-12">
        <Link to="/" className="self-start" aria-label="CrewMate home">
          <Logo />
        </Link>
        <div className="m-auto w-full max-w-sm py-10">
          <Outlet />
        </div>
      </main>
      <div aria-hidden="true" className="relative hidden overflow-hidden bg-paper lg:block">
        <Thread className="absolute top-[46%] -left-6 w-[112%] text-terracotta" />
        <p className="slip absolute top-[18%] left-[12%] w-60 -rotate-6 bg-mustard-soft p-5 text-read">That thing you said at 2 a.m.</p>
        <p className="slip absolute top-[31%] left-[52%] w-64 rotate-3 bg-mustard p-5 text-read font-semibold">The one you keep coming back to</p>
        <p className="slip absolute top-[65%] left-[20%] w-56 rotate-2 bg-mustard-soft p-5 text-read">A question from the comments</p>
        <p className="absolute top-[21%] left-[56%] rotate-2 font-hand text-3xl text-link">start here</p>
        <Arrow className="absolute top-[24%] left-[74%] rotate-[70deg] text-link" />
      </div>
    </div>
  )
}
