import { useEffect } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { Link } from 'react-router'
import { MyReservationDetailPage, MyReservationsPage } from '../features/my-reservations/MyReservations'
import { useVerifiedSession } from '../features/auth/session'

export function MyReservationSessionRoute({ detail }: { detail: boolean }) {
  const session = useVerifiedSession()
  const client = useQueryClient()
  useEffect(() => {
    if (session.isPending || session.isFetching || session.isError) return
    const memberId = session.data?.id
    client.removeQueries({ predicate: query =>
      (query.queryKey[0] === 'my-reservations' || query.queryKey[0] === 'my-reservation') && query.queryKey[1] !== memberId })
  }, [client, session.data, session.isPending, session.isFetching, session.isError])
  if (session.isPending || session.isFetching) return <main className="shell"><p role="status">계정 정보를 확인하고 있습니다.</p></main>
  if (session.isError) return <main className="shell"><p role="alert">계정 정보를 확인하지 못했습니다.</p><button onClick={() => void session.refetch()}>다시 확인</button></main>
  if (!session.data) return <main className="shell"><p>로그인이 필요합니다.</p><Link to="/login">로그인</Link></main>
  return detail ? <MyReservationDetailPage key={session.data.id} memberId={session.data.id} />
    : <MyReservationsPage key={session.data.id} memberId={session.data.id} />
}
