import type { UserRole } from '../../features/user/types'

export type RouteRequirement = 'PUBLIC' | 'AUTH' | 'ADMIN' | 'CUSTOMER'
export type RouteAccessDecision = 'ALLOW' | 'WAIT' | 'REDIRECT_LOGIN' | 'FORBIDDEN'

export function resolveRouteAccess(
  role: UserRole | null,
  requirement: RouteRequirement,
  initializing = false,
): RouteAccessDecision {
  if (requirement === 'PUBLIC') return 'ALLOW'
  if (initializing) return 'WAIT'
  if (role === null) return 'REDIRECT_LOGIN'
  if (requirement !== 'AUTH' && role !== requirement) return 'FORBIDDEN'
  return 'ALLOW'
}
