import { useState } from 'react'
import { useSession } from '../auth/session'
import { BookingResult } from '../booking/BookingPanel'
import type { BookingResult as Receipt } from '../booking/api'
import { useQuery } from '@tanstack/react-query'
import { Link, useParams } from 'react-router'
import { fetchRoom, isValidRoomId, RoomApiError } from './api'
import { AvailabilityPanel } from '../availability/AvailabilityPanel'
import { facilityDate } from '../availability/date'
import { StudyIcon } from '../../shared/StudyIcon'
import { roomArtwork } from '../../shared/roomArtwork'

export function RoomDetailPage() {
  const { roomId } = useParams()
  const session = useSession()
  const [receipt, setReceipt] = useState<Receipt | null>(null)
  if (receipt && (receipt.roomId !== roomId || (session.isSuccess && session.data?.id !== receipt.memberId))) setReceipt(null)
  const valid = isValidRoomId(roomId)
  const room = useQuery({
    queryKey: ['room', roomId],
    queryFn: ({ signal }) => fetchRoom(roomId!, signal),
    enabled: valid,
  })

  const visibleReceipt = valid && receipt && session.data?.id === receipt.memberId ? receipt : null

  return (
    <main className="shell">
      <Link className="back-link" to="/"><StudyIcon name="left" width="16" height="16" />스터디룸 목록으로</Link>
      {!valid && <div role="alert"><h1>올바르지 않은 스터디룸 주소입니다</h1><p>목록에서 공간을 다시 선택해 주세요.</p></div>}
      {valid && room.isPending && <p role="status">스터디룸을 불러오는 중입니다.</p>}
      {valid && room.isError && visibleReceipt && <p role="status">룸 정보를 갱신하지 못했습니다. 아래 예약은 이미 확정되었습니다.</p>}
      {valid && room.isError && !visibleReceipt && (room.error instanceof RoomApiError && room.error.status === 404
        ? <div role="alert"><h1>스터디룸을 찾을 수 없습니다</h1><p>삭제되었거나 이용할 수 없는 공간입니다.</p></div>
        : <div role="alert"><h1>정보를 불러오지 못했습니다</h1><button onClick={() => void room.refetch()}>다시 시도</button></div>)}
      {valid && room.isSuccess && <article>
        {!visibleReceipt && <AvailabilityPanel key={roomId + ':' + facilityDate(room.data.serverNow, room.data.bookingPolicy.timezone)}
          roomId={roomId!} bookingPolicy={room.data.bookingPolicy} serverNow={room.data.serverNow} onReloadPolicy={room.refetch}
          room={room.data} onBooked={setReceipt}
          overview={<div className="room-overview">
            <img className="room-detail-image" src={roomArtwork(roomId!)} alt="" width="1376" height="768" />
            <div className="room-overview-copy"><h1>{room.data.name}</h1>
              <dl className="details">
                <div><dt>위치</dt><dd>{room.data.location}</dd></div>
                <div><dt>수용 인원</dt><dd>최대 {room.data.capacity}명 · 단독 이용</dd></div>
                <div><dt>이용 시간</dt><dd>{room.data.bookingPolicy.businessOpen} – {room.data.bookingPolicy.businessClose}</dd></div>
              </dl>
              {room.data.description && <p className="description">{room.data.description}</p>}
            </div>
          </div>} />}
      </article>}
      {visibleReceipt && <BookingResult reservation={visibleReceipt} onReset={() => setReceipt(null)} />}
    </main>
  )
}
