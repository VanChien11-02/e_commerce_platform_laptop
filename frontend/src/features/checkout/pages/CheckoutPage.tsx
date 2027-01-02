import { isModuleMockEnabled } from '../../../shared/api/featureFlags'
import { useAuth } from '../../../shared/auth/AuthContext'
import { DemoCheckoutPage } from './DemoCheckoutPage'
import { RealCheckoutPage } from './RealCheckoutPage'

export function CheckoutPage() {
  const { user } = useAuth()
  if (isModuleMockEnabled('checkout')) return <DemoCheckoutPage />
  return user ? <RealCheckoutPage key={user.id} user={user} /> : null
}
