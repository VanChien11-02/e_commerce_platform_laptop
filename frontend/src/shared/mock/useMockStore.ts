import { useSyncExternalStore } from 'react'
import { mockStore } from './mockStore'
import { getSimulatedClock, subscribeClock } from '../utils/vnClock'

let version = 0
const combinedListeners = new Set<() => void>()

function bump() {
  version++
  combinedListeners.forEach(fn => fn())
}

mockStore.subscribe(bump)
subscribeClock(bump)

function subscribeAll(listener: () => void) {
  combinedListeners.add(listener)
  return () => combinedListeners.delete(listener)
}

export function useStoreVersion(): number {
  return useSyncExternalStore(subscribeAll, () => version, () => version)
}

export function useVnClockPreset() {
  useStoreVersion()
  return getSimulatedClock()
}
