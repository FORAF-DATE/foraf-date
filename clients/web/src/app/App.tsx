import { BrowserRouter } from 'react-router-dom'
import AppRouter from '../routes/AppRouter'

const routerBaseName = import.meta.env.BASE_URL.replace(/\/$/, '') || '/'

export default function App() {
  return (
    <BrowserRouter basename={routerBaseName}>
      <AppRouter />
    </BrowserRouter>
  )
}
