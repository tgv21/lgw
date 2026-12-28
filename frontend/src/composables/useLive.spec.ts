import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { defineComponent, h, ref } from 'vue'
import { flushPromises, mount } from '@vue/test-utils'
import { useLive, type Live } from './useLive'
import { openEventStream, type ServerEvent } from '../api/events'
import { ApiError } from '../api/client'

vi.mock('../api/events', () => ({ openEventStream: vi.fn() }))

/** The streams opened so far: push events into them, or end them. */
interface FakeStream {
  path: string
  push: (event: string, data: unknown) => void
  end: () => void
  aborted: () => boolean
}
let streams: FakeStream[]

function acceptStreams() {
  vi.mocked(openEventStream).mockImplementation(
    (path, onEvent, signal) =>
      new Promise<void>((resolve) => {
        streams.push({
          path,
          push: (event, data) => onEvent({ event, data: JSON.stringify(data) } as ServerEvent),
          end: resolve,
          aborted: () => signal.aborted,
        })
        signal.addEventListener('abort', () => resolve())
      }),
  )
}

function follow(load = vi.fn(() => Promise.resolve('loaded'))) {
  const received = ref<string[]>([])
  let live!: Live
  const view = mount(
    defineComponent({
      setup() {
        live = useLive<string>({ path: () => '/api/games/g1/events', load, onData: (d) => received.value.push(d), fallbackMs: 50 })
        return () => h('div')
      },
    }),
  )
  return { view, received, live: () => live, load }
}

describe('useLive', () => {
  beforeEach(() => {
    streams = []
  })

  afterEach(() => {
    vi.useRealTimers()
    vi.clearAllMocks()
  })

  it('applies each state pushed by the stream, without any request', async () => {
    acceptStreams()
    const { received, live, load } = follow()
    await flushPromises()

    streams[0]!.push('update', 'v1')
    streams[0]!.push('update', 'v2')

    expect(streams[0]!.path).toBe('/api/games/g1/events')
    expect(received.value).toEqual(['v1', 'v2'])
    expect(live().connected.value).toBe(true)
    expect(load).not.toHaveBeenCalled()
  })

  it('opens a new stream at once when the server ends one, and closes it on unmount', async () => {
    acceptStreams()
    const { view } = follow()
    await flushPromises()
    streams[0]!.push('update', 'v1')

    streams[0]!.end()
    await flushPromises()
    expect(streams).toHaveLength(2)

    view.unmount()
    expect(streams[1]!.aborted()).toBe(true)
  })

  it('reads the state with requests while the stream is down, then opens it again', async () => {
    vi.useFakeTimers()
    vi.mocked(openEventStream).mockRejectedValueOnce(new ApiError(0, 'Serveur injoignable', ''))
    const { received, live } = follow()
    await flushPromises()

    expect(received.value).toEqual(['loaded']) // read at once
    expect(live().connected.value).toBe(false)

    acceptStreams()
    await vi.advanceTimersByTimeAsync(1000) // first retry after 1 s, reading meanwhile
    expect(received.value.length).toBeGreaterThan(1)
    expect(streams).toHaveLength(1)
    streams[0]!.push('update', 'live again')
    expect(live().connected.value).toBe(true)
  })

  it('stops with a 404 when the lobby or the game is gone', async () => {
    acceptStreams()
    const { live } = follow()
    await flushPromises()

    streams[0]!.push('gone', 'lobby:l1')
    await flushPromises()

    expect(live().error.value?.status).toBe(404)
    expect(streams[0]!.aborted()).toBe(true)
    expect(streams).toHaveLength(1)
  })

  it('stops with a 404 when the stream is refused as unknown', async () => {
    vi.mocked(openEventStream).mockRejectedValue(new ApiError(404, 'Not Found', ''))
    const { live, load } = follow()
    await flushPromises()

    expect(live().error.value?.status).toBe(404)
    expect(openEventStream).toHaveBeenCalledTimes(1)
    expect(load).not.toHaveBeenCalled()
  })
})
