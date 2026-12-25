import { useRef, useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { adminRoomApi } from '../rooms/api'
import { closureApi, ClosureApiError, type Closure } from './api'
import './closures.css'

const seoulTime = (value: string) => `${value.length === 16 ? `${value}:00` : value}+09:00`
const format = new Intl.DateTimeFormat('ko-KR', { timeZone: 'Asia/Seoul', dateStyle: 'medium', timeStyle: 'short' })
function message(error: unknown) {
  if (!(error instanceof ClosureApiError)) return '요청을 처리하지 못했습니다. 다시 시도해 주세요.'
  if (error.status === 401) return '로그인이 필요합니다.'
  if (error.status === 403) return '운영자 권한 또는 보안 확인을 다시 확인해 주세요.'
  if (error.code === 'CLOSURE_CONFLICT') return '해당 시간에 예약 또는 다른 운영 제한이 있습니다.'
  if (error.code === 'ROOM_INACTIVE') return '비활성 스터디룸에는 새 제한을 등록할 수 없습니다.'
  if (error.code === 'ROOM_NOT_FOUND' || error.code === 'CLOSURE_NOT_FOUND') return '대상을 찾을 수 없습니다. 목록을 다시 확인해 주세요.'
  if (error.code === 'VALIDATION_ERROR') return '입력값과 제한 시간을 확인해 주세요.'
  return '요청을 처리하지 못했습니다. 다시 시도해 주세요.'
}
export function ClosuresPage({ memberId }: { memberId: string }) {
  const client = useQueryClient()
  const [page, setPage] = useState(0), [roomPage, setRoomPage] = useState(0)
  const [status, setStatus] = useState<'' | Closure['status']>('')
  const [roomId, setRoomId] = useState(''), [start, setStart] = useState(''), [end, setEnd] = useState(''), [reason, setReason] = useState('')
  const [confirm, setConfirm] = useState<string | null>(null)
  const submitting = useRef(false)
  const rooms = useQuery({ queryKey: ['admin-rooms', roomPage], queryFn: ({ signal }) => adminRoomApi.list(roomPage, signal), retry: false })
  const list = useQuery({ queryKey: ['admin-closures', memberId, page, status], queryFn: ({ signal }) => closureApi.list(page, status, signal), retry: false })
  async function refresh() { await Promise.all(['admin-closures', 'availability', 'admin-reservations', 'my-reservations'].map(key => client.invalidateQueries({ queryKey: [key] }))) }
  const create = useMutation({ mutationFn: () => closureApi.create({ roomId, startAt: seoulTime(start), endAt: seoulTime(end), reason }), retry: false,
    onSuccess: async () => { setStart(''); setEnd(''); setReason(''); setPage(0); await refresh() }, onSettled: () => { submitting.current = false } })
  const release = useMutation({ mutationFn: (id: string) => closureApi.release(id), retry: false,
    onSuccess: async () => { setConfirm(null); await refresh() }, onSettled: () => { submitting.current = false } })
  const submit = (event: FormEvent<HTMLFormElement>) => { event.preventDefault(); if (submitting.current) return; submitting.current = true; create.mutate() }
  return <main className="shell closures"><h1>운영 제한 시간</h1><p>청소와 점검 등 예약을 제한할 시간을 관리합니다. 입력 시간은 한국 시간 기준입니다.</p>
    <section className="notice" aria-labelledby="closure-create"><h2 id="closure-create">제한 시간 등록</h2>
      {rooms.isPending && <p role="status">스터디룸을 불러오는 중입니다.</p>}
      {rooms.isError && <div role="alert"><p>스터디룸을 불러오지 못했습니다.</p><button onClick={() => void rooms.refetch()}>다시 시도</button></div>}
      {rooms.isSuccess && <><form onSubmit={submit}><fieldset disabled={create.isPending}>
        <label htmlFor="closure-room">스터디룸</label><select id="closure-room" value={roomId} required onChange={e => setRoomId(e.target.value)}>
          <option value="">스터디룸 선택</option>{rooms.data.content.filter(r => r.status === 'ACTIVE').map(r => <option key={r.id} value={r.id}>{r.name}</option>)}
          {roomId && !rooms.data.content.some(r => r.id === roomId && r.status === 'ACTIVE') && <option value={roomId}>선택한 룸 ID {roomId}</option>}
        </select>
        <label htmlFor="closure-start">시작 시각 (한국 시간)</label><input id="closure-start" type="datetime-local" step="60" value={start} required onChange={e => setStart(e.target.value)} />
        <label htmlFor="closure-end">종료 시각 (한국 시간)</label><input id="closure-end" type="datetime-local" step="60" value={end} required onChange={e => setEnd(e.target.value)} />
        <label htmlFor="closure-reason">제한 사유</label><textarea id="closure-reason" value={reason} required onChange={e => setReason(e.target.value)} />
        <p>분 단위로 시간을 설정할 수 있습니다. 시작은 현재보다 미래, 종료는 시작보다 나중이어야 합니다. 기존 예약과 겹치면 등록할 수 없습니다.</p>
        {create.isError && <p role="alert">{message(create.error)}</p>}<button type="submit">{create.isPending ? '등록 중…' : '제한 등록'}</button>
      </fieldset></form><nav aria-label="스터디룸 선택 페이지"><button disabled={roomPage === 0} onClick={() => setRoomPage(roomPage - 1)}>이전 룸</button>{' '}
        <span>{roomPage + 1} 페이지</span>{' '}<button disabled={(roomPage + 1) * rooms.data.size >= rooms.data.totalElements} onClick={() => setRoomPage(roomPage + 1)}>다음 룸</button></nav></>}
    </section>
    <section aria-labelledby="closure-list"><h2 id="closure-list">제한 시간 목록</h2>
      <label htmlFor="closure-status">상태</label>{' '}<select id="closure-status" value={status} onChange={e => { setStatus(e.target.value as typeof status); setPage(0) }}><option value="">전체</option><option value="ACTIVE">활성</option><option value="RELEASED">해제됨</option></select>
      {list.isPending && <p role="status">제한 시간을 불러오는 중입니다.</p>}
      {list.isError && <div role="alert"><p>{message(list.error)}</p><button onClick={() => void list.refetch()}>다시 시도</button></div>}
      {list.isSuccess && <>{list.data.content.length === 0 ? <p>표시할 제한 시간이 없습니다.</p> : <ul className="closure-list">{list.data.content.map(item => <li key={item.id}>
        <strong>{rooms.data?.content.find(room => room.id === item.roomId)?.name ?? `룸 ID ${item.roomId}`}</strong><p>{format.format(new Date(item.startAt))} ~ {format.format(new Date(item.endAt))}</p><p>{item.reason}</p>
        <span>{item.status === 'ACTIVE' ? '활성' : '해제됨'}</span>{item.status === 'ACTIVE' && confirm !== item.id && <button onClick={() => { release.reset(); setConfirm(item.id) }}>제한 해제</button>}
        {confirm === item.id && <div><p>이 제한을 해제하시겠습니까?</p>{release.isError && <p role="alert">{message(release.error)}</p>}<button disabled={release.isPending} onClick={() => { if (submitting.current) return; submitting.current = true; release.mutate(item.id) }}>해제 확인</button>{' '}<button disabled={release.isPending} onClick={() => setConfirm(null)}>돌아가기</button></div>}
      </li>)}</ul>}<nav aria-label="제한 시간 페이지"><button disabled={page === 0} onClick={() => setPage(page - 1)}>이전</button>{' '}<span>{page + 1} 페이지</span>{' '}<button disabled={(page + 1) * list.data.size >= list.data.totalElements} onClick={() => setPage(page + 1)}>다음</button></nav></>}
    </section>
  </main>
}
