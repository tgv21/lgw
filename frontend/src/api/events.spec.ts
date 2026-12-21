import { afterEach, describe, expect, it, vi } from 'vitest'
import { EventStreamParser, openEventStream, type ServerEvent } from './events'
import { ApiError } from './client'
import { devUser } from '../auth/devUser'

function parse(...chunks: string[]): ServerEvent[] {
  const events: ServerEvent[] = []
  const parser = new EventStreamParser((e) => events.push(e))
  chunks.forEach((chunk) => parser.push(chunk))
  return events
}

/** A streamed answer, sent in `chunks`. */
function streamed(chunks: string[], status = 200): Response {
  const encoder = new TextEncoder()
  const body = new ReadableStream<Uint8Array>({
    start(controller) {
      chunks.forEach((chunk) => controller.enqueue(encoder.encode(chunk)))
      controller.close()
    },
  })
  return new Response(body, { status, headers: { 'Content-Type': 'text/event-stream' } })
}

describe('EventStreamParser', () => {
  it('reads named events, as Spring sends them', () => {
    expect(parse('event:update\ndata:{"id":"l1"}\n\nevent:gone\ndata:lobby:l1\n\n')).toEqual([
      { event: 'update', data: '{"id":"l1"}' },
      { event: 'gone', data: 'lobby:l1' },
    ])
  })

  it('waits for the end of an event split across chunks', () => {
    expect(parse('event:upd', 'ate\nda', 'ta: {"a":', '1}\n', '\n')).toEqual([{ event: 'update', data: '{"a":1}' }])
    expect(parse('event:update\ndata:x\n')).toEqual([]) // not finished yet
  })

  it('skips comments, joins data lines and accepts CRLF', () => {
    expect(parse(':ping\n\n', 'data:a\r\ndata:b\r\n\r\n')).toEqual([{ event: 'message', data: 'a\nb' }])
  })
})

describe('openEventStream', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    devUser.clear()
  })

  it('follows the stream with the dev player headers, until it ends', async () => {
    devUser.set({ id: 'alice', name: 'Alice' })
    const fetchMock = vi.fn<typeof fetch>(() => Promise.resolve(streamed(['event:update\ndata:1\n\n', ':ping\n\nevent:update\ndata:2\n\n'])))
    vi.stubGlobal('fetch', fetchMock)
    const events: ServerEvent[] = []

    await openEventStream('/api/games/g1/events', (e) => events.push(e), new AbortController().signal)

    expect(events.map((e) => e.data)).toEqual(['1', '2'])
    const [path, init] = fetchMock.mock.calls[0]!
    expect(path).toBe('/api/games/g1/events')
    expect(init?.headers).toMatchObject({ Accept: 'text/event-stream', 'X-Lgw-Dev-User': 'alice' })
  })

  it('fails with the HTTP status when refused', async () => {
    vi.stubGlobal('fetch', vi.fn(() => Promise.resolve(new Response(null, { status: 404 }))))

    const error = await openEventStream('/api/games/nope/events', () => {}, new AbortController().signal).catch((e) => e)

    expect(error).toBeInstanceOf(ApiError)
    expect((error as ApiError).status).toBe(404)
  })
})
