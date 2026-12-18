import { afterEach, describe, expect, it, vi } from 'vitest'
import { createAuthApi, AuthApiError } from './api'

const member = { id: '9007199254740993', name: '가상회원', email: 'member@example.test', role: 'USER', createdAt: '2026-12-07T00:00:00Z', updatedAt: '2026-12-07T00:00:00Z' }
afterEach(() => vi.unstubAllGlobals())

describe('세션 API', () => {
  it('주피터 기본 경로·쿠키와 CSRF를 사용하고 로그인·로그아웃 후 토큰을 새로 받는다', async () => {
    let token = 0
    const calls: { path: string, init?: RequestInit }[] = []
    vi.stubGlobal('fetch', vi.fn(async (path: string, init?: RequestInit) => {
      calls.push({ path, init })
      if (path.endsWith('/csrf')) return Response.json({ headerName: 'X-CSRF-TOKEN', token: `token-${++token}` })
      if (path.endsWith('/logout')) return new Response(null, { status: 204 })
      return Response.json(member)
    }))
    const api = createAuthApi('/jupyter/user/test/proxy/absolute/5173/')
    await api.login({ email: member.email, password: 'Test-only-pass' })
    await api.logout()
    expect(calls.filter(c => c.path.endsWith('/csrf'))).toHaveLength(3)
    const login = calls.find(c => c.path.endsWith('/login'))!
    const logout = calls.find(c => c.path.endsWith('/logout'))!
    expect(login.init?.credentials).toBe('same-origin')
    expect(new Headers(login.init?.headers).get('X-CSRF-TOKEN')).toBe('token-1')
    expect(new Headers(logout.init?.headers).get('X-CSRF-TOKEN')).toBe('token-2')
    expect(calls.every(c => c.path.startsWith('/jupyter/user/test/proxy/absolute/5173/api/v1/auth/'))).toBe(true)
  })
  it('익명 me는 null, 일시 장애는 오류로 구별하고 실패한 변경 요청은 재전송하지 않는다', async () => {
    const fetcher = vi.fn().mockResolvedValueOnce(new Response(null, { status: 401 }))
      .mockResolvedValueOnce(Response.json({ code: 'SERVICE_TEMPORARILY_UNAVAILABLE' }, { status: 503 }))
      .mockResolvedValueOnce(Response.json({ headerName: 'X-CSRF-TOKEN', token: 'token' }))
      .mockResolvedValueOnce(Response.json({ code: 'RATE_LIMIT_EXCEEDED', fieldErrors: [] }, { status: 429, headers: { 'Retry-After': '12' } }))
    vi.stubGlobal('fetch', fetcher)
    const api = createAuthApi('/')
    expect(await api.me()).toBeNull()
    await expect(api.me()).rejects.toMatchObject({ status: 503 })
    await expect(api.login({ email: member.email, password: 'Test-only-pass' })).rejects.toMatchObject({ status: 429, retryAfter: 12 })
    expect(fetcher).toHaveBeenCalledTimes(4)
  })
  it('정수 ID나 해시가 섞인 잘못된 회원 응답을 거절한다', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(Response.json({ ...member, id: 123, passwordHash: 'private' })))
    await expect(createAuthApi('/').me()).rejects.toBeInstanceOf(AuthApiError)
  })
})
