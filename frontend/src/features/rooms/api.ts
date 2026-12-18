import { z } from 'zod'

const roomSchema = z.strictObject({
  id: z.string().regex(/^[1-9][0-9]*$/),
  name: z.string(),
  location: z.string(),
  capacity: z.number().int().min(1).max(100),
  description: z.string().nullable(),
  status: z.literal('ACTIVE'),
  createdAt: z.iso.datetime({ offset: true }),
  updatedAt: z.iso.datetime({ offset: true }),
})

const roomPageSchema = z.strictObject({
  content: z.array(roomSchema),
  page: z.number().int().nonnegative(),
  size: z.number().int().min(1).max(100),
  totalElements: z.number().int().nonnegative(),
})

export const bookingPolicySchema = z.strictObject({
    timezone: z.literal('Asia/Seoul'),
    businessOpen: z.string(),
    businessClose: z.string(),
    slotMinutes: z.number().int().positive(),
    minReservationMinutes: z.number().int().positive(),
    maxReservationMinutes: z.number().int().positive(),
    bookingWindowDays: z.number().int().positive(),
  })
const roomDetailSchema = roomSchema.extend({
  bookingPolicy: bookingPolicySchema,
  serverNow: z.iso.datetime({ offset: true }),
})

export type Room = z.infer<typeof roomSchema>

export class RoomApiError extends Error {
  readonly status: number

  constructor(status: number) {
    super('스터디룸 정보를 불러오지 못했습니다.')
    this.status = status
  }
}

const endpoint = `${import.meta.env.BASE_URL}api/v1/rooms`

async function request(path: string, signal: AbortSignal): Promise<unknown> {
  const response = await fetch(path, { signal, headers: { Accept: 'application/json' } })
  if (!response.ok) throw new RoomApiError(response.status)
  return response.json()
}

export async function fetchRooms(page: number, signal: AbortSignal) {
  const params = new URLSearchParams({ page: String(page), size: '20' })
  return roomPageSchema.parse(await request(`${endpoint}?${params}`, signal))
}

export async function fetchRoom(id: string, signal: AbortSignal) {
  return roomDetailSchema.parse(await request(`${endpoint}/${encodeURIComponent(id)}`, signal))
}

export function isValidRoomId(id: string | undefined): id is string {
  return !!id && /^[1-9][0-9]*$/.test(id) && id.length <= 19 && BigInt(id) <= 9223372036854775807n
}
