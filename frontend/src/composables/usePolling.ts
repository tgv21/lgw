// Refreshes data at a fixed interval while the component is mounted, for what the backend does not push
// (the list of lobbies). A lobby and a game are pushed: see useLive.

import { onBeforeUnmount, onMounted, ref, type Ref } from 'vue'

/** An error of a read: an `ApiError` (with its HTTP `status`) or any other error. */
export type PollingError = Error & { status?: number }

export interface Polling {
  /** Error of the last read, `null` once a read succeeds. */
  error: Ref<PollingError | null>
  loading: Ref<boolean>
  refresh: () => Promise<void>
}

/**
 * @param load reads the data; its errors are kept in `error`
 */
export function usePolling(load: () => Promise<void>, intervalMs = 1000): Polling {
  const error = ref<PollingError | null>(null)
  const loading = ref(true)
  let timer: ReturnType<typeof setTimeout> | undefined
  let stopped = false
  let running = false

  async function tick() {
    if (running) return
    running = true
    try {
      await load()
      error.value = null
    } catch (e) {
      error.value = e instanceof Error ? e : new Error(String(e))
    } finally {
      running = false
      loading.value = false
    }
  }

  function schedule() {
    if (stopped) return
    timer = setTimeout(async () => {
      if (document.visibilityState !== 'hidden') {
        await tick()
      }
      schedule()
    }, intervalMs)
  }

  onMounted(async () => {
    await tick()
    schedule()
  })
  onBeforeUnmount(() => {
    stopped = true
    clearTimeout(timer)
  })

  return { error, loading, refresh: tick }
}
