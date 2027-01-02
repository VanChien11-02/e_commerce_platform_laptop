import { isModuleMockEnabled } from './featureFlags'
import { httpClient } from './httpClient'

export interface NewsletterSubscription {
  id: number
  email: string
  subscribedAt: string
  alreadySubscribed: boolean
}

export async function subscribeNewsletter(email: string): Promise<NewsletterSubscription> {
  if (isModuleMockEnabled('auth')) {
    return {
      id: Date.now(),
      email: email.trim().toLowerCase(),
      subscribedAt: new Date().toISOString(),
      alreadySubscribed: false,
    }
  }
  const res = await httpClient.post<NewsletterSubscription>('/newsletter/subscriptions', { email: email.trim() })
  return res.data
}

export async function fetchAdminNewsletterSubscriptions(): Promise<NewsletterSubscription[]> {
  if (isModuleMockEnabled('auth')) {
    return []
  }
  const res = await httpClient.get<NewsletterSubscription[]>('/admin/newsletter/subscriptions')
  return res.data
}
