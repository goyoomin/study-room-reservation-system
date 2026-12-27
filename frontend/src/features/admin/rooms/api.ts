import { z } from 'zod'

const id = z.string().refine(value => /^[1-9][0-9]*$/.test(value) && value.length <= 19 && BigInt(value) <= 9223372036854775807n)
const roomSchema = z.strictObject({
  id, name: z.string(), location: z.string(), capacity: z.number().int().min(1).max(100),
  description: z.string().nullable(), status: z.enum(['ACTIVE', 'INACTIVE']),
  createdAt: z.iso.datetime({ offset: true }), updatedAt: z.iso.datetime({ offset: true }),
})
const pageSchema = z.strictObject({ content: z.array(roomSchema), page: z.number().int().nonnegative(),
  size: z.number().int().min(1).max(100), totalElements: z.number().int().nonnegative() })
const csrfSchema = z.strictObject({ headerName: z.literal('X-CSRF-TOKEN'), token: z.string().min(1) })
const problemSchema = z.object({ code: z.string().optional() })

export type AdminRoom = z.infer<typeof roomSchema>
export type RoomCreate = { name: string, location: string, capacity: number, description: string | null, status: AdminRoom['status'] }
export type RoomPatch = Partial<Omit<RoomCreate, 'status'>>

export class AdminRoomApiError extends Error {
  readonly status: number
  readonly code: string
  constructor(status: number, code: string) { super('요청을 처리하지 못했습니다.'); this.status = status; this.code = code }
}

export function createAdminRoomApi(base = import.meta.env.BASE_URL) {
  const prefix = base.replace(/\/?$/, '/')
  const endpoint = `${prefix}api/v1/admin/rooms`
  async function request(path: string, init: RequestInit = {}) {
    let response: Response
    try { response = await fetch(path, { ...init, credentials: 'same-origin', cache: 'no-store' }) }
    catch { throw new AdminRoomApiError(0, 'NETWORK_ERROR') }
    if (!response.ok) {
      const parsed = problemSchema.safeParse(await response.json().catch(() => null))
      throw new AdminRoomApiError(response.status, parsed.success ? parsed.data.code ?? 'UNKNOWN_ERROR' : 'UNKNOWN_ERROR')
    }
    return response
  }
  async function json<T>(response: Response, schema: z.ZodType<T>): Promise<T> {
    const parsed = schema.safeParse(await response.json().catch(() => null))
    if (!parsed.success) throw new AdminRoomApiError(502, 'INVALID_RESPONSE')
    return parsed.data
  }
  async function change(path: string, method: 'POST' | 'PATCH', body: unknown) {
    // 인증 상태가 바뀌어도 오래된 토큰을 재사용하지 않도록 매 변경 직전에 발급받는다.
    const csrf = await json(await request(`${prefix}api/v1/auth/csrf`), csrfSchema)
    const response = await request(path, { method, headers: { 'Content-Type': 'application/json', [csrf.headerName]: csrf.token }, body: JSON.stringify(body) })
    return json(response, roomSchema)
  }
  return {
    async list(page: number, signal: AbortSignal) {
      return json(await request(`${endpoint}?${new URLSearchParams({ page: String(page), size: '20' })}`, { signal }), pageSchema)
    },
    create: (value: RoomCreate) => change(endpoint, 'POST', value),
    patch: (roomId: string, value: RoomPatch) => change(`${endpoint}/${encodeURIComponent(id.parse(roomId))}`, 'PATCH', value),
    status: (roomId: string, status: AdminRoom['status']) => change(`${endpoint}/${encodeURIComponent(id.parse(roomId))}/status`, 'PATCH', { status }),
  }
}

export const adminRoomApi = createAdminRoomApi()
