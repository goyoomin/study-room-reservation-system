import { useQuery, type QueryClient } from '@tanstack/react-query'
import { authApi } from './api'

export const memberKey = ['auth', 'me'] as const
export async function replaceSession(client: QueryClient, member: Awaited<ReturnType<typeof authApi.me>>) {
  await client.cancelQueries()
  // 구독 중인 회원 쿼리는 유지해야 계정 메뉴도 인증 전환을 즉시 받는다.
  client.removeQueries({ predicate: query => query.queryKey.length !== memberKey.length
    || query.queryKey.some((part, index) => part !== memberKey[index]) })
  client.getMutationCache().clear()
  client.setQueryData(memberKey, member)
}
export function useSession() {
  return useQuery({ queryKey: memberKey, queryFn: () => authApi.me(), retry: false, staleTime: 30_000,
    enabled: typeof window !== 'undefined' })
}
