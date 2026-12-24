import type { mockStore } from '../../shared/mock/mockStore'

export type CartLineView = ReturnType<typeof mockStore.getCart>[number]
