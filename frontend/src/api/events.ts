// Server-Sent Events of the backend (see backend/README.md, "Live updates"): the state of a lobby or a game,
// pushed at once and after each change.
//
// Read with fetch rather than EventSource: EventSource cannot send headers, and the dev login names the player
// with the X-Lgw-Dev-User header.

import { ApiError, devHeaders } from './client'

export interface ServerEvent {
  /** `update`, `gone`… (`message` when the server names none). */
  event: string
  data: string
}

/** Reads a text/event-stream as it arrives, chunk by chunk, and hands each complete event to `onEvent`. */
export class EventStreamParser {
  private buffer = ''
  private event = ''
  private data: string[] = []

  constructor(private readonly onEvent: (event: ServerEvent) => void) {}

  push(chunk: string): void {
    this.buffer += chunk
    let end: number
    while ((end = this.buffer.indexOf('\n')) >= 0) {
      const line = this.buffer.slice(0, end).replace(/\r$/, '')
      this.buffer = this.buffer.slice(end + 1)
      this.line(line)
    }
  }

  private line(line: string): void {
    if (line === '') {
      // A blank line ends the event.
      if (this.data.length) {
        this.onEvent({ event: this.event || 'message', data: this.data.join('\n') })
      }
      this.event = ''
      this.data = []
      return
    }
    if (line.startsWith(':')) return // comment (keep-alive)
    const colon = line.indexOf(':')
    const field = colon < 0 ? line : line.slice(0, colon)
    const value = colon < 0 ? '' : line.slice(colon + 1).replace(/^ /, '')
    if (field === 'event') this.event = value
    else if (field === 'data') this.data.push(value)
  }
}

/**
 * Follows a stream until the server ends it or `signal` aborts it.
 *
 * @throws ApiError if the server refuses it (404 unknown, 401 not logged in…) or cannot be reached
 */
export async function openEventStream(
  path: string,
  onEvent: (event: ServerEvent) => void,
  signal: AbortSignal,
): Promise<void> {
  let response: Response
  try {
    response = await fetch(path, {
      headers: { Accept: 'text/event-stream', ...devHeaders() },
      credentials: 'same-origin',
      cache: 'no-store',
      signal,
    })
  } catch (e) {
    if (signal.aborted) return
    throw new ApiError(0, 'Serveur injoignable', e instanceof Error ? e.message : String(e))
  }
  if (!response.ok || !response.body) {
    throw new ApiError(response.status, response.statusText, '')
  }
  const reader = response.body.getReader()
  const decoder = new TextDecoder()
  const parser = new EventStreamParser(onEvent)
  try {
    for (;;) {
      const { value, done } = await reader.read()
      if (done) return
      parser.push(decoder.decode(value, { stream: true }))
    }
  } catch (e) {
    if (signal.aborted) return
    throw new ApiError(0, 'Connexion perdue', e instanceof Error ? e.message : String(e))
  }
}
