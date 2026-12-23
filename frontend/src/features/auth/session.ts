import { useQuery, useQueryClient, type QueryClient, type Query } from '@tanstack/react-query'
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
  const client = useQueryClient()
  return useQuery({ queryKey: memberKey, queryFn: async ({ signal }) => {
    const member = await authApi.me(signal)
    signal.throwIfAborted()
    const previous = client.getQueryData<Awaited<ReturnType<typeof authApi.me>>>(memberKey)
    if (previous?.id !== member?.id || previous?.role !== member?.role) {
      // 화면이 닫혀 있어도 이전 세션의 개인정보 조회와 캐시는 남기지 않는다.
      const privateQueries = { predicate: (query: Query) => query.queryKey[0] === 'admin' || query.queryKey[0] === 'reservations' }
      await client.cancelQueries(privateQueries)
      signal.throwIfAborted()
      client.removeQueries(privateQueries)
      client.getMutationCache().clear()
    }
    return member
  }, retry: false, staleTime: 30_000,
    enabled: typeof window !== 'undefined' })
}

/** 개인정보 화면은 진입·탭 복귀 때 세션을 다시 확인한다. */
export function useVerifiedSession() {
  return useQuery({ queryKey: memberKey, queryFn: () => authApi.me(), retry: false, staleTime: 0,
    refetchOnMount: 'always', refetchOnWindowFocus: 'always', enabled: typeof window !== 'undefined' })
}
