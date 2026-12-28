// Follows the list of lobbies, a lobby or a game as the backend pushes it (Server-Sent Events), instead of
// polling it.
//
// - The stream sends the whole state at once, then after each change: no request while nothing happens.
// - When the stream breaks (backend restarted, network…), it is opened again, after 1 s, 2 s, 4 s… up to 15 s;
//   meanwhile the state is read with a plain request every few seconds, so the page stays up to date.
// - A stream ending normally (the server closes it after a while) is opened again at once.
// - `gone` (lobby deleted) or a 404 ends it all, with a 404 `error`.

import { onBeforeUnmount, onMounted, ref, type Ref } from 'vue'
import { ApiError } from '../api/client'
import { openEventStream, type ServerEvent } from '../api/events'

/** An error of a read: an `ApiError` (with its HTTP `status`) or any other error. */
export type LiveError = Error & { status?: number }

export interface LiveOptions<T> {
  /** Path of the stream, e.g. `/api/games/g1/events`. */
  path: () => string
  /** Reads the state with a plain request, while the stream is down. */
  load: () => Promise<T>
  /** A new state, from the stream or from `load`. */
  onData: (data: T) => void
  /** Time between two plain reads while the stream is down. */
  fallbackMs?: number
  /** Longest wait before opening the stream again. */
  maxRetryMs?: number
}

export interface Live {
  /** Error of the last attempt, `null` once the state arrives. */
  error: Ref<LiveError | null>
  /** Whether the stream is open and delivering. */
  connected: Ref<boolean>
}

const FIRST_RETRY_MS = 1000

export function useLive<T>(options: LiveOptions<T>): Live {
  const { fallbackMs = 3000, maxRetryMs = 15000 } = options
  const error = ref<LiveError | null>(null)
  const connected = ref(false)
  let stopped = false
  let controller: AbortController | null = null
  let wake: (() => void) | null = null
  /** Whether the current stream delivered a state. */
  let delivered = false

  function onEvent(event: ServerEvent) {
    if (event.event === 'update') {
      options.onData(JSON.parse(event.data) as T)
      delivered = true
      connected.value = true
      error.value = null
    } else if (event.event === 'gone') {
      error.value = new ApiError(404, 'Not Found', "Ce salon ou cette partie n'existe plus.")
      stop()
    }
  }

  async function load() {
    try {
      options.onData(await options.load())
      error.value = null
    } catch (e) {
      error.value = e instanceof Error ? e : new Error(String(e))
      if (error.value.status === 404) stop()
    }
  }

  /** Waits `ms`, reading the state every `fallbackMs` meanwhile; returns early when stopped. */
  async function waitReading(ms: number) {
    const until = Date.now() + ms
    while (!stopped && Date.now() < until) {
      await sleep(Math.min(fallbackMs, until - Date.now()))
      if (!stopped) await load()
    }
  }

  function sleep(ms: number): Promise<void> {
    return new Promise((resolve) => {
      const timer = setTimeout(done, ms)
      function done() {
        clearTimeout(timer)
        wake = null
        resolve()
      }
      wake = done
    })
  }

  async function follow() {
    let retryMs = FIRST_RETRY_MS
    while (!stopped) {
      controller = new AbortController()
      delivered = false
      try {
        await openEventStream(options.path(), onEvent, controller.signal)
        connected.value = false
        if (delivered) {
          retryMs = FIRST_RETRY_MS // closed by the server after a while: open a new one at once
        } else if (!stopped) {
          await waitReading(retryMs) // closed before saying anything: do not insist
          retryMs = Math.min(retryMs * 2, maxRetryMs)
        }
      } catch (e) {
        connected.value = false
        error.value = e instanceof Error ? e : new Error(String(e))
        if (error.value.status === 404) break
        if (!stopped) await load()
        await waitReading(retryMs)
        retryMs = Math.min(retryMs * 2, maxRetryMs)
      }
    }
  }

  function stop() {
    stopped = true
    connected.value = false
    controller?.abort()
    wake?.()
  }

  onMounted(follow)
  onBeforeUnmount(stop)

  return { error, connected }
}
