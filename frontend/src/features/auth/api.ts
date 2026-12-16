import { z } from 'zod'
import { memberSchema, type LoginInput, type SignupInput } from './schema'

const csrfSchema = z.object({ headerName: z.literal('X-CSRF-TOKEN'), token: z.string().min(1) }).strict()
const problemSchema = z.object({
  code: z.string().optional(),
  fieldErrors: z.array(z.object({ field: z.string(), message: z.string() })).optional(),
})
const messages: Record<string, string> = {
  INVALID_CREDENTIALS: '이메일 또는 비밀번호가 올바르지 않습니다.',
  EMAIL_ALREADY_EXISTS: '이미 사용 중인 이메일입니다.',
  VALIDATION_ERROR: '입력값을 확인해 주세요.',
  CSRF_INVALID: '요청 보안 검증에 실패했습니다. 다시 시도해 주세요.',
  AUTHENTICATION_REQUIRED: '다시 로그인해 주세요.',
  RATE_LIMIT_EXCEEDED: '로그인 요청이 많습니다. 잠시 후 다시 시도해 주세요.',
}
export class AuthApiError extends Error {
  readonly status: number
  readonly code: string
  readonly fields: { field: string, message: string }[]
  readonly retryAfter: number
  constructor(status: number, code: string, fields: { field: string, message: string }[] = [], retryAfter = 0) {
    super(messages[code] ?? '요청을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.')
    this.status = status; this.code = code; this.fields = fields; this.retryAfter = retryAfter
  }
}
export function createAuthApi(base = import.meta.env.BASE_URL) {
  const endpoint = `${base.replace(/\/?$/, '/')}api/v1/auth/`
  let csrf: Promise<z.infer<typeof csrfSchema>> | undefined
  async function request(path: string, init: RequestInit = {}) {
    let response: Response
    try { response = await fetch(endpoint + path, { ...init, credentials: 'same-origin', cache: 'no-store' }) }
    catch { throw new AuthApiError(0, 'NETWORK_ERROR') }
    if (!response.ok) {
      const parsed = problemSchema.safeParse(await response.json().catch(() => ({})))
      const problem = parsed.success ? parsed.data : undefined
      const retry = Number(response.headers.get('Retry-After'))
      if (problem?.code === 'CSRF_INVALID') csrf = undefined
      throw new AuthApiError(response.status, problem?.code ?? 'UNKNOWN_ERROR', problem?.fieldErrors,
        Number.isFinite(retry) && retry > 0 ? retry : 0)
    }
    return response
  }
  function token() {
    if (!csrf) csrf = request('csrf').then(response => response.json()).then(data => csrfSchema.parse(data)).catch(() => {
      csrf = undefined; throw new AuthApiError(0, 'CSRF_UNAVAILABLE')
    })
    return csrf
  }
  async function post(path: string, body?: unknown) {
    const security = await token()
    return request(path, { method: 'POST', headers: { 'Content-Type': 'application/json', [security.headerName]: security.token },
      ...(body === undefined ? {} : { body: JSON.stringify(body) }) })
  }
  async function readMember(response: Response) {
    const parsed = memberSchema.safeParse(await response.json().catch(() => null))
    if (!parsed.success) throw new AuthApiError(502, 'INVALID_RESPONSE')
    return parsed.data
  }
  async function renewCsrf() {
    csrf = undefined
    // 인증 전환은 이미 성공했다. 새 토큰 조회 실패로 성공한 로그인/로그아웃을 재전송하지 않는다.
    await token().catch(() => undefined)
  }
  return {
    async me(signal?: AbortSignal) {
      try { return await readMember(await request('me', { signal })) }
      catch (error) { if (error instanceof AuthApiError && error.status === 401) return null; throw error }
    },
    async signup(input: SignupInput) { return readMember(await post('signup', input)) },
    async login(input: LoginInput) {
      const response = await post('login', input)
      await renewCsrf()
      return readMember(response)
    },
    async logout() { await post('logout'); await renewCsrf() },
  }
}
export const authApi = createAuthApi()
