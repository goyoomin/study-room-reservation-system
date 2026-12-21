import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, Route, Routes } from 'react-router'
import { AuthForm, AccountPage, AuthNavigation } from '../features/auth/AuthPages'
import { RoomDetailPage } from '../features/rooms/RoomDetailPage'
import { RoomListPage } from '../features/rooms/RoomListPage'
import { MyReservationSessionRoute } from './MyReservationSessionRoute'

function NotFoundPage() {
  return <main className="shell"><h1>페이지를 찾을 수 없습니다</h1><Link to="/">처음으로 돌아가기</Link></main>
}

export function App() {
  const [client] = useState(() => new QueryClient({ defaultOptions: { queries: { retry: false, staleTime: 30_000 } } }))
  return <QueryClientProvider client={client}>
    <AuthNavigation />
    <Routes>
      <Route path="/" element={<RoomListPage />} />
      <Route path="/rooms/:roomId" element={<RoomDetailPage />} />
      <Route path="/login" element={<AuthForm key="login" mode="login" />} />
      <Route path="/signup" element={<AuthForm key="signup" mode="signup" />} />
      <Route path="/account" element={<AccountPage />} />
      <Route path="/my-reservations" element={<MyReservationSessionRoute detail={false} />} />
      <Route path="/my-reservations/:reservationId" element={<MyReservationSessionRoute detail />} />
      <Route path="*" element={<NotFoundPage />} />
    </Routes>
  </QueryClientProvider>
}
