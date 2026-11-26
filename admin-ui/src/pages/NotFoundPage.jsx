import { Link } from 'react-router-dom'
import { EmptyState } from '../components/ui'

export default function NotFoundPage() {
  return (
    <section className="panel">
      <EmptyState
        title="This page does not exist"
        action={
          <Link to="/overview" className="button button-primary">
            Go to the overview
          </Link>
        }
      >
        Check the address, or use the menu above.
      </EmptyState>
    </section>
  )
}
