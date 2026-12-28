import { z } from 'zod'

const id = z.string().refine(value => /^[1-9][0-9]*$/.test(value) && value.length <= 19 && BigInt(value) <= 9223372036854775807n)
const instant = z.iso.datetime({ offset: true })
const reservationSchema = z.strictObject({
  id, memberId: id, roomId: id, roomName: z.string(), startAt: instant, endAt: instant,
  originalEndAt: instant.optional(),
  attendeeCount: z.number().int().min(1).max(100), status: z.enum(['ACTIVE', 'CANCELLED']),
  createdAt: instant, updatedAt: instant, cancelledAt: instant.nullable(), cancelledBy: id.nullable(),
})
const pageSchema = z.strictObject({ content: z.array(reservationSchema), page: z.number().int().nonnegative(),
  size: z.number().int().min(1).max(100), totalElements: z.number().int().nonnegative() })
const csrfSchema = z.strictObject({ headerName: z.literal('X-CSRF-TOKEN'), token: z.string().min(1) })
const problemSchema = z.object({ code: z.string().optional() })
export type MyReservation = z.infer<typeof reservationSchema>
export type ReservationStatus = MyReservation['status']

export class MyReservationApiError extends Error {
  readonly status: number
  readonly code: string
  constructor(status: number, code: string) { super('예약 정보를 처리하지 못했습니다.'); this.status = status; this.code = code }
}
export const validReservationId = (value: string | undefined): value is string => id.safeParse(value).success

export function createMyReservationApi(base = import.meta.env.BASE_URL) {
  const prefix = base.replace(/\/?$/, '/')
  async function request(path: string, init: RequestInit = {}) {
    let response: Response
    try { response = await fetch(`${prefix}api/v1/${path}`, { ...init, credentials: 'same-origin', cache: 'no-store' }) }
    catch (error) {
      if (init.signal?.aborted) throw error
      throw new MyReservationApiError(0, 'NETWORK_ERROR')
    }
    if (!response.ok) {
      const problem = problemSchema.safeParse(await response.json().catch(() => null))
      throw new MyReservationApiError(response.status, problem.success ? problem.data.code ?? 'UNKNOWN_ERROR' : 'UNKNOWN_ERROR')
    }
    return response
  }
  async function parse<T>(response: Response, schema: z.ZodType<T>) {
    const parsed = schema.safeParse(await response.json().catch(() => null))
    if (!parsed.success) throw new MyReservationApiError(502, 'INVALID_RESPONSE')
    return parsed.data
  }
  return {
    async list(page: number, status: ReservationStatus | '', signal: AbortSignal) {
      const params = new URLSearchParams({ page: String(page), size: '20' })
      if (status) params.set('status', status)
      return parse(await request(`reservations/me?${params}`, { signal }), pageSchema)
    },
    async detail(reservationId: string, signal: AbortSignal) {
      if (!validReservationId(reservationId)) throw new MyReservationApiError(400, 'VALIDATION_ERROR')
      const result = await parse(await request(`reservations/${reservationId}`, { signal }), reservationSchema)
      if (result.id !== reservationId) throw new MyReservationApiError(502, 'INVALID_RESPONSE')
      return result
    },
    async cancel(reservationId: string) {
      if (!validReservationId(reservationId)) throw new MyReservationApiError(400, 'VALIDATION_ERROR')
      const token = await parse(await request('auth/csrf'), csrfSchema)
      const response = await request(`reservations/${reservationId}`, { method: 'DELETE', headers: { [token.headerName]: token.token } })
      if (response.status !== 204) throw new MyReservationApiError(502, 'INVALID_RESPONSE')
    },
  }
}
export const myReservationApi = createMyReservationApi()
