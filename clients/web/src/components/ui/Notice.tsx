import type { ReactNode } from 'react'

interface NoticeProps {
  children: ReactNode
}

export default function Notice({ children }: NoticeProps) {
  return (
    <div className="notice" role="status">
      {children}
    </div>
  )
}
