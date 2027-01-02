type AttemptStorage = Pick<Storage, 'getItem' | 'setItem' | 'removeItem'>
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const key = (userId: number) => `laptopstore_checkout_attempt_v1_${userId}`
export function readAttempt(userId: number, storage: AttemptStorage = sessionStorage): string | null {
  const value = storage.getItem(key(userId))
  if (value && !uuid.test(value)) throw new Error('Dữ liệu lần đặt hàng chưa hợp lệ. Vui lòng kiểm tra đơn hàng trước khi tiếp tục.')
  return value
}
export function saveAttempt(userId: number, value: string, storage: AttemptStorage = sessionStorage): void {
  if (!uuid.test(value)) throw new Error('Mã lần đặt hàng phải là UUID.')
  storage.setItem(key(userId), value)
}
export function clearAttempt(userId: number, storage: AttemptStorage = sessionStorage): void { storage.removeItem(key(userId)) }
