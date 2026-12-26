import { QueryClient, QueryClientProvider, useQueryClient } from '@tanstack/react-query'
import { useEffect, useState } from 'react'
import { Link, Route, Routes } from 'react-router'
import { AuthForm, AccountPage, AuthNavigation } from '../features/auth/AuthPages'
import { RoomDetailPage } from '../features/rooms/RoomDetailPage'
import { AdminReservationsPage } from '../features/admin/reservations/AdminReservationsPage'
import { RoomListPage } from '../features/rooms/RoomListPage'
import { RoomAdminPage } from '../features/admin/rooms/RoomAdminPage'
import { ClosuresPage } from '../features/admin/closures/ClosuresPage'
import { useSession, useVerifiedSession } from '../features/auth/session'
import { MyReservationSessionRoute } from './MyReservationSessionRoute'

function NotFoundPage() {
  return <main className="shell"><h1>페이지를 찾을 수 없습니다</h1><Link to="/">처음으로 돌아가기</Link></main>
}

function AdminRoomsRoute() {
  const session = useSession()
  if (session.isPending) return <main className="shell"><p role="status">계정 정보를 확인하고 있습니다.</p></main>
  if (session.isError) return <main className="shell"><p role="alert">계정 정보를 확인하지 못했습니다.</p><button onClick={() => void session.refetch()}>다시 확인</button></main>
  if (!session.data) return <main className="shell"><p>로그인이 필요합니다.</p><Link to="/login">로그인</Link></main>
  if (session.data.role !== 'ADMIN') return <main className="shell"><p role="alert">운영자 권한이 필요합니다.</p></main>
  return <RoomAdminPage key={session.data.id} />
}

export function AdminClosuresRoute() {
  const client = useQueryClient()
  const session = useVerifiedSession()
  useEffect(() => {
    if (session.isPending || session.isFetching || session.isError) return
    const id = session.data?.role === 'ADMIN' ? session.data.id : undefined
    client.removeQueries({ predicate: query => query.queryKey[0] === 'admin-closures' && query.queryKey[1] !== id })
  }, [client, session.data, session.isPending, session.isFetching, session.isError])
  if (session.isPending || session.isFetching) return <main className="shell"><p role="status">계정 정보를 확인하고 있습니다.</p></main>
  if (session.isError) return <main className="shell"><p role="alert">계정 정보를 확인하지 못했습니다.</p><button onClick={() => void session.refetch()}>다시 확인</button></main>
  if (!session.data) return <main className="shell"><p>로그인이 필요합니다.</p><Link to="/login">로그인</Link></main>
  if (session.data.role !== 'ADMIN') return <main className="shell"><p role="alert">운영자 권한이 필요합니다.</p></main>
  return <ClosuresPage key={session.data.id} memberId={session.data.id} />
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
      <Route path="/admin/reservations" element={<AdminReservationsPage />} />
      <Route path="/account" element={<AccountPage />} />
      <Route path="/my-reservations" element={<MyReservationSessionRoute detail={false} />} />
      <Route path="/my-reservations/:reservationId" element={<MyReservationSessionRoute detail />} />
      <Route path="/admin/rooms" element={<AdminRoomsRoute />} />
      <Route path="/admin/closures" element={<AdminClosuresRoute />} />
      <Route path="*" element={<NotFoundPage />} />
    </Routes>
  </QueryClientProvider>
}
