export function createResetSubmission(setBusy: (busy: boolean) => void, onError: (failure: unknown) => void) {
  let current: symbol | undefined
  return {
    // Bỏ qua phản hồi khi rời trang. Lệnh ghi đã gửi vẫn có thể hoàn tất ở máy chủ.
    cancel() {
      current = undefined
    },
    async run<T>(request: () => Promise<T>, onSuccess: (result: T) => void) {
      if (current) return
      const id = Symbol()
      current = id
      setBusy(true)
      try {
        const result = await request()
        if (current === id) onSuccess(result)
      } catch (failure) {
        if (current === id) onError(failure)
      } finally {
        if (current === id) {
          current = undefined
          setBusy(false)
        }
      }
    },
  }
}
