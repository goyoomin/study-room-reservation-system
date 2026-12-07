import { useQuery } from '@tanstack/react-query'
import { authApi } from './api'

export const memberKey = ['auth', 'me'] as const
export function useSession() {
  return useQuery({ queryKey: memberKey, queryFn: () => authApi.me(), retry: false, staleTime: 30_000,
    enabled: typeof window !== 'undefined' })
}
