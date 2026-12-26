import { z } from 'zod'
const id = z.string().refine(v => /^[1-9][0-9]*$/.test(v) && v.length <= 19 && BigInt(v) <= 9223372036854775807n)
const closure = z.strictObject({ id, roomId: id, startAt: z.iso.datetime({ offset: true }), endAt: z.iso.datetime({ offset: true }),
  reason: z.string(), status: z.enum(['ACTIVE', 'RELEASED']), createdBy: id, releasedBy: id.nullable(),
  createdAt: z.iso.datetime({ offset: true }), updatedAt: z.iso.datetime({ offset: true }), releasedAt: z.iso.datetime({ offset: true }).nullable() })
const page = z.strictObject({ content: z.array(closure), page: z.number().int().nonnegative(), size: z.number().int().positive(), totalElements: z.number().int().nonnegative() })
const token = z.strictObject({ headerName: z.literal('X-CSRF-TOKEN'), token: z.string().min(1) })
const problem = z.object({ code: z.string().optional() })
export type Closure = z.infer<typeof closure>
export type ClosureInput = { roomId: string; startAt: string; endAt: string; reason: string }
export class ClosureApiError extends Error {
  readonly status: number
  readonly code: string
  constructor(status: number, code: string) { super('운영 제한 요청을 처리하지 못했습니다.'); this.status = status; this.code = code }
}
export function createClosureApi(base = import.meta.env.BASE_URL) {
  const prefix = base.replace(/\/?$/, '/')
  const endpoint = `${prefix}api/v1/admin/closures`
  async function request(url: string, init: RequestInit = {}) {
    let response: Response
    try { response = await fetch(url, { ...init, credentials: 'same-origin', cache: 'no-store' }) }
    catch (error) { if (init.signal?.aborted) throw error; throw new ClosureApiError(0, 'NETWORK_ERROR') }
    if (!response.ok) {
      const result = problem.safeParse(await response.json().catch(() => null))
      throw new ClosureApiError(response.status, result.success ? result.data.code ?? 'UNKNOWN_ERROR' : 'UNKNOWN_ERROR')
    }
    return response
  }
  async function json<T>(response: Response, schema: z.ZodType<T>): Promise<T> {
    const result = schema.safeParse(await response.json().catch(() => null))
    if (!result.success) throw new ClosureApiError(502, 'INVALID_RESPONSE')
    return result.data
  }
  async function csrf() { return json(await request(`${prefix}api/v1/auth/csrf`), token) }
  return {
    async list(index: number, status: '' | Closure['status'], signal: AbortSignal) {
      const params = new URLSearchParams({ page: String(index), size: '20' }); if (status) params.set('status', status)
      return json(await request(`${endpoint}?${params}`, { signal }), page)
    },
    async create(value: ClosureInput) {
      const t = await csrf()
      return json(await request(endpoint, { method: 'POST', headers: { 'Content-Type': 'application/json', [t.headerName]: t.token }, body: JSON.stringify(value) }), closure)
    },
    async release(closureId: string) {
      const t = await csrf(); const response = await request(`${endpoint}/${encodeURIComponent(id.parse(closureId))}`, { method: 'DELETE', headers: { [t.headerName]: t.token } })
      if (response.status !== 204) throw new ClosureApiError(502, 'INVALID_RESPONSE')
    },
  }
}
export const closureApi = createClosureApi()
