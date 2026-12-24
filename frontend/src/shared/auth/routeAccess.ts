import type { UserRole } from '../mock/types'

export type RouteRequirement = 'PUBLIC' | 'AUTH' | 'ADMIN'
export type RouteAccessDecision = 'ALLOW' | 'REDIRECT_LOGIN' | 'FORBIDDEN'

export function resolveRouteAccess(
  role: UserRole | null,
  requirement: RouteRequirement,
): RouteAccessDecision {
  if (requirement === 'PUBLIC') return 'ALLOW'
  if (role === null) return 'REDIRECT_LOGIN'
  if (requirement === 'ADMIN' && role !== 'ADMIN') return 'FORBIDDEN'
  return 'ALLOW'
}
