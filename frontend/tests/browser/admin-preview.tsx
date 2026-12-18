import { createRoot } from 'react-dom/client'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { RoomAdminPage } from '../../src/features/admin/rooms/RoomAdminPage'
import '../../src/index.css'

createRoot(document.getElementById('root')!).render(
  <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
    <RoomAdminPage />
  </QueryClientProvider>,
)
