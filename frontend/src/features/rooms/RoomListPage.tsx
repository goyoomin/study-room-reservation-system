import { useQuery } from '@tanstack/react-query'
import { Link, useSearchParams } from 'react-router'
import { fetchRooms } from './api'
import { StudyIcon } from '../../shared/StudyIcon'
import { roomArtwork } from '../../shared/roomArtwork'

export function RoomListPage() {
  const [params, setParams] = useSearchParams()
  const rawPage = params.get('page') ?? '0'
  const candidate = Number(rawPage)
  const page = /^[0-9]+$/.test(rawPage) && Number.isSafeInteger(candidate) && candidate <= 2147483647 ? candidate : 0
  const rooms = useQuery({ queryKey: ['rooms', page], queryFn: ({ signal }) => fetchRooms(page, signal) })
  const changePage = (next: number) => setParams(next === 0 ? {} : { page: String(next) })

  return (
    <main className="shell">
      <header className="page-header">
        <h1>스터디룸 예약</h1>
        <p>날짜와 시간을 확인하고 나에게 맞는 스터디룸을 선택하세요.</p>
      </header>
      <section aria-labelledby="room-list-heading">
        <h2 id="room-list-heading" className="sr-only">이용 가능한 공간</h2>
        {rooms.isPending && <p role="status">스터디룸을 불러오는 중입니다.</p>}
        {rooms.isError && <div role="alert" className="notice"><p>스터디룸을 불러오지 못했습니다.</p><button onClick={() => void rooms.refetch()}>다시 시도</button></div>}
        {rooms.isSuccess && <>
          {rooms.data.content.length === 0
            ? <p className="notice">표시할 스터디룸이 없습니다.</p>
            : <ul className="room-list">{rooms.data.content.map((room) => (
                <li key={room.id}>
                  <Link className="room-card" to={`/rooms/${room.id}`}>
                    <img className="room-card-image" src={roomArtwork(room.id)} alt="" width="1376" height="768" loading="lazy" />
                    <div className="room-card-body">
                      <div className="room-card-heading"><div><strong>{room.name}</strong><span className="room-location">{room.location}</span></div>
                        <span className="room-capacity"><StudyIcon name="users" width="13" height="13" />최대 {room.capacity}명</span></div>
                      {room.description && <p className="room-card-description">{room.description}</p>}
                      <div className="room-card-footer"><span>선택한 시간 동안 단독 이용</span><span className="primary-link">시간 선택 <StudyIcon name="arrow" width="16" height="16" /></span></div>
                    </div>
                  </Link>
                </li>
              ))}</ul>}
          <nav aria-label="스터디룸 목록 페이지" className="pagination">
            <button onClick={() => changePage(page - 1)} disabled={page === 0}>이전</button>
            <span aria-live="polite">{page + 1} 페이지</span>
            <button onClick={() => changePage(page + 1)} disabled={(page + 1) * rooms.data.size >= rooms.data.totalElements}>다음</button>
          </nav>
        </>}
      </section>
    </main>
  )
}
