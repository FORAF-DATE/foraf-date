import { Outlet } from 'react-router-dom'

/** Centers the sign-in card; signed-in pages use the full-width shell instead. */
export default function AuthFrame() {
  return (
    <main className="page">
      <Outlet />
    </main>
  )
}