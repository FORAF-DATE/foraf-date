import { BrowserRouter } from 'react-router-dom'
import AppRoutes from './routes/AppRoutes'

const routerBaseName = import.meta.env.BASE_URL.replace(/\/$/, '') || '/'

export default function App() {
  return (
    <BrowserRouter basename={routerBaseName}>
      <AppRoutes />
    </BrowserRouter>
  )
}
