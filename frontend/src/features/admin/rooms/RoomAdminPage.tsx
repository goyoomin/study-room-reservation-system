import { useRef, useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useForm } from 'react-hook-form'
import { z } from 'zod'
import { adminRoomApi, AdminRoomApiError, type AdminRoom, type RoomCreate, type RoomPatch } from './api'
import './room-admin.css'

// 서버의 고정 경계 공백 집합과 같으며 설명에는 적용하지 않는다.
const trimBoundary = (value: string) => value.replace(/^[\t\n\v\f\r \u0085\u00a0\u1680\u2000-\u200a\u2028\u2029\u202f\u205f\u3000]+|[\t\n\v\f\r \u0085\u00a0\u1680\u2000-\u200a\u2028\u2029\u202f\u205f\u3000]+$/g, '')
const length = (value: string) => [...value].length
const formSchema = z.strictObject({
  name: z.string().transform(trimBoundary).refine(value => length(value) >= 1 && length(value) <= 50, '이름은 1~50자로 입력해 주세요.'),
  location: z.string().refine(value => length(trimBoundary(value)) >= 1 && length(value) <= 100, '위치는 1~100자로 입력해 주세요.'),
  capacity: z.string().regex(/^[0-9]+$/, '수용 인원은 1~100명의 정수로 입력해 주세요.')
    .refine(value => Number(value) >= 1 && Number(value) <= 100, '수용 인원은 1~100명의 정수로 입력해 주세요.'),
  description: z.string().refine(value => length(value) <= 1000, '설명은 1,000자 이하로 입력해 주세요.'),
  status: z.enum(['ACTIVE', 'INACTIVE']),
})
type Values = z.input<typeof formSchema>

function errorMessage(error: unknown) {
  if (!(error instanceof AdminRoomApiError)) return '요청을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.'
  if (error.status === 401) return '로그인이 필요합니다.'
  if (error.status === 403) return error.code === 'CSRF_INVALID' ? '보안 확인에 실패했습니다. 다시 시도해 주세요.' : '운영자 권한이 필요합니다.'
  if (error.code === 'ROOM_NAME_DUPLICATED') return '이미 사용 중인 룸 이름입니다.'
  if (error.code === 'ROOM_CAPACITY_EXCEEDED') return '기존 예약 인원보다 정원을 줄일 수 없습니다.'
  if (error.code === 'ROOM_NOT_FOUND') return '스터디룸을 찾을 수 없습니다. 목록을 다시 확인해 주세요.'
  if (error.code === 'VALIDATION_ERROR') return '입력값을 확인해 주세요.'
  return '요청을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.'
}

async function refreshRooms(client: ReturnType<typeof useQueryClient>) {
  await Promise.all(['admin-rooms', 'rooms', 'room', 'availability'].map(key => client.invalidateQueries({ queryKey: [key] })))
}

function RoomForm({ room, close }: { room: AdminRoom | null, close: () => void }) {
  const client = useQueryClient()
  const submitting = useRef(false)
  const { register, handleSubmit, setError, setFocus, clearErrors, formState: { errors } } = useForm<Values>({
    defaultValues: { name: room?.name ?? '', location: room?.location ?? '', capacity: room ? String(room.capacity) : '',
      description: room?.description ?? '', status: room?.status ?? 'ACTIVE' },
  })
  const mutation = useMutation({
    mutationFn: async (value: z.output<typeof formSchema>) => {
      const data: RoomCreate = { ...value, capacity: Number(value.capacity), description: value.description === '' ? null : value.description }
      if (!room) return adminRoomApi.create(data)
      const changes: RoomPatch = {}
      if (data.name !== room.name) changes.name = data.name
      if (data.location !== room.location) changes.location = data.location
      if (data.capacity !== room.capacity) changes.capacity = data.capacity
      if (data.description !== room.description) changes.description = data.description
      if (Object.keys(changes).length === 0) return room
      return adminRoomApi.patch(room.id, changes)
    },
    retry: false,
    onSuccess: async () => { await refreshRooms(client); close() },
    onSettled: () => { submitting.current = false },
  })
  const submit = (event: FormEvent<HTMLFormElement>) => { void handleSubmit(raw => {
    clearErrors()
    const result = formSchema.safeParse(raw)
    if (!result.success) {
      for (const issue of result.error.issues) {
        const key = issue.path[0] as keyof Values
        setError(key, { message: issue.message })
      }
      const first = result.error.issues[0]?.path[0] as keyof Values | undefined
      if (first) setFocus(first)
      return
    }
    if (submitting.current) return
    submitting.current = true
    mutation.mutate(result.data)
  })(event) }
  return <section className="room-admin-form" aria-labelledby="admin-form-title">
    <h2 id="admin-form-title">{room ? '스터디룸 수정' : '스터디룸 등록'}</h2>
    <form onSubmit={submit} noValidate aria-busy={mutation.isPending}>
      <fieldset disabled={mutation.isPending}>
        <div className="room-admin-field"><label htmlFor="admin-room-name">이름</label>
          <input id="admin-room-name" {...register('name')} required aria-invalid={Boolean(errors.name)} aria-describedby={errors.name ? 'admin-room-name-error' : undefined} />
          {errors.name && <p id="admin-room-name-error" className="room-admin-error">{errors.name.message}</p>}</div>
        <div className="room-admin-field"><label htmlFor="admin-room-location">위치</label>
          <input id="admin-room-location" {...register('location')} required aria-invalid={Boolean(errors.location)} aria-describedby={errors.location ? 'admin-room-location-error' : undefined} />
          {errors.location && <p id="admin-room-location-error" className="room-admin-error">{errors.location.message}</p>}</div>
        <div className="room-admin-field"><label htmlFor="admin-room-capacity">수용 인원</label>
          <input id="admin-room-capacity" type="number" min="1" max="100" step="1" {...register('capacity')} required aria-invalid={Boolean(errors.capacity)} aria-describedby={errors.capacity ? 'admin-room-capacity-error' : undefined} />
          {errors.capacity && <p id="admin-room-capacity-error" className="room-admin-error">{errors.capacity.message}</p>}</div>
        <div className="room-admin-field"><label htmlFor="admin-room-description">설명 <span>(선택)</span></label>
          <textarea id="admin-room-description" rows={4} {...register('description')} aria-invalid={Boolean(errors.description)} aria-describedby={errors.description ? 'admin-room-description-error' : undefined} />
          {errors.description && <p id="admin-room-description-error" className="room-admin-error">{errors.description.message}</p>}</div>
        {!room && <div className="room-admin-field"><label htmlFor="admin-room-status">운영 상태</label>
          <select id="admin-room-status" {...register('status')}><option value="ACTIVE">활성</option><option value="INACTIVE">비활성</option></select></div>}
        {mutation.isError && <p role="alert" className="room-admin-error">{errorMessage(mutation.error)}</p>}
        <div className="room-admin-actions"><button type="submit">{mutation.isPending ? '저장 중…' : '저장'}</button><button type="button" onClick={close}>취소</button></div>
      </fieldset>
    </form>
  </section>
}

export function RoomAdminPage() {
  const client = useQueryClient()
  const [page, setPage] = useState(0)
  const [form, setForm] = useState<AdminRoom | 'new' | null>(null)
  const [confirm, setConfirm] = useState<AdminRoom | null>(null)
  const changingStatus = useRef(false)
  const rooms = useQuery({ queryKey: ['admin-rooms', page], queryFn: ({ signal }) => adminRoomApi.list(page, signal), retry: false })
  const status = useMutation({
    mutationFn: (room: AdminRoom) => adminRoomApi.status(room.id, room.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE'),
    retry: false,
    onSuccess: async () => { await refreshRooms(client); setConfirm(null) },
    onSettled: () => { changingStatus.current = false },
  })
  return <main className="shell room-admin">
    <header className="page-header"><p className="eyebrow">STUDYROOM</p><h1>스터디룸 관리</h1><p>스터디룸 정보와 운영 상태를 관리합니다.</p></header>
    {form !== null ? <RoomForm key={form === 'new' ? 'new' : form.id} room={form === 'new' ? null : form} close={() => setForm(null)} /> : <>
      <div className="room-admin-heading"><h2>전체 스터디룸</h2><button type="button" onClick={() => setForm('new')}>스터디룸 등록</button></div>
      {rooms.isPending && <p role="status">스터디룸을 불러오는 중입니다.</p>}
      {rooms.isError && <div role="alert" className="notice"><p>{errorMessage(rooms.error)}</p><button type="button" onClick={() => void rooms.refetch()}>다시 시도</button></div>}
      {rooms.isSuccess && <>
        {rooms.data.content.length === 0 ? <p className="notice">등록된 스터디룸이 없습니다.</p> : <ul className="room-admin-list">
          {rooms.data.content.map(room => <li key={room.id} className="room-admin-card">
            <div className="room-admin-info"><strong>{room.name}</strong><p>{room.location} · 최대 {room.capacity}명</p><span className="room-admin-status">{room.status === 'ACTIVE' ? '활성' : '비활성'}</span></div>
            <div className="room-admin-actions"><button type="button" onClick={() => setForm(room)} aria-label={`${room.name} 수정`}>수정</button>
              <button type="button" onClick={() => { status.reset(); setConfirm(room) }} aria-label={`${room.name} ${room.status === 'ACTIVE' ? '비활성화' : '활성화'}`}>{room.status === 'ACTIVE' ? '비활성화' : '활성화'}</button></div>
          </li>)}
        </ul>}
        <nav aria-label="운영 룸 목록 페이지" className="pagination"><button type="button" onClick={() => setPage(page - 1)} disabled={page === 0}>이전</button>
          <span aria-live="polite">{page + 1} 페이지</span><button type="button" onClick={() => setPage(page + 1)} disabled={(page + 1) * rooms.data.size >= rooms.data.totalElements}>다음</button></nav>
      </>}
      {confirm && <section className="notice room-admin-confirm" aria-labelledby="room-admin-confirm-title">
        <h2 id="room-admin-confirm-title">운영 상태 변경</h2>
        <p><strong>{confirm.name}</strong>을(를) {confirm.status === 'ACTIVE' ? '비활성화' : '활성화'}하시겠습니까?</p>
        {confirm.status === 'ACTIVE' && <p>기존 예약과 운영 제한은 유지됩니다.</p>}
        {status.isError && <p role="alert" className="room-admin-error">{errorMessage(status.error)}</p>}
        <div className="room-admin-actions"><button type="button" disabled={status.isPending} onClick={() => {
          if (changingStatus.current) return
          changingStatus.current = true
          status.mutate(confirm)
        }}>{status.isPending ? '처리 중…' : '변경 확인'}</button>
          <button type="button" disabled={status.isPending} onClick={() => setConfirm(null)}>취소</button></div>
      </section>}
    </>}
  </main>
}
