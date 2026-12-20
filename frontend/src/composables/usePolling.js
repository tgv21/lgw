// Refreshes data at a fixed interval while the component is mounted. The backend has no push yet:
// the lobby and the game are read again every second.

import { onBeforeUnmount, onMounted, ref } from 'vue'

/**
 * @param {() => Promise<void>} load reads the data; its errors are kept in `error`
 * @param {number} intervalMs
 */
export function usePolling(load, intervalMs = 1000) {
  const error = ref(null)
  const loading = ref(true)
  let timer = null
  let stopped = false
  let running = false

  async function tick() {
    if (running) return
    running = true
    try {
      await load()
      error.value = null
    } catch (e) {
      error.value = e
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
