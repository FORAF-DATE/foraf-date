import type { ReactNode } from 'react'

interface PageHeaderProps {
  title: string
  subtitle: string
  /** Given for a section inside a page: its title is a second level heading with this id. */
  sectionId?: string
  action?: ReactNode
}

export default function PageHeader({ title, subtitle, sectionId, action }: PageHeaderProps) {
  return (
    <div className="page-header">
      <div>
        {sectionId ? <h2 id={sectionId}>{title}</h2> : <h1>{title}</h1>}
        <p className="subtitle">{subtitle}</p>
      </div>
      {action}
    </div>
  )
}
