import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError, readCookie, request } from './client.js'
import { devUser } from '../auth/devUser.js'

function answer(status, body) {
  return Promise.resolve(new Response(body === undefined ? null : JSON.stringify(body), { status }))
}

describe('request', () => {
  let fetchMock

  beforeEach(() => {
    fetchMock = vi.fn(() => answer(200, { ok: true }))
    vi.stubGlobal('fetch', fetchMock)
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    devUser.clear()
    document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT'
  })

  it('sends JSON and returns the JSON answer', async () => {
    expect(await request('POST', '/api/lobbies', { map: 'hamlet' })).toEqual({ ok: true })

    const [path, init] = fetchMock.mock.calls[0]
    expect(path).toBe('/api/lobbies')
    expect(init.method).toBe('POST')
    expect(init.body).toBe('{"map":"hamlet"}')
    expect(init.headers['Content-Type']).toBe('application/json')
    expect(init.credentials).toBe('same-origin')
  })

  it('sends the CSRF token back on unsafe requests only', async () => {
    document.cookie = 'XSRF-TOKEN=abc%3D'

    await request('POST', '/api/lobbies/l1/join')
    await request('GET', '/api/lobbies')

    expect(fetchMock.mock.calls[0][1].headers['X-XSRF-TOKEN']).toBe('abc=')
    expect(fetchMock.mock.calls[1][1].headers['X-XSRF-TOKEN']).toBeUndefined()
  })

  it('names the dev player in headers', async () => {
    devUser.set({ id: 'alice', name: 'Alice la Louve' })

    await request('GET', '/api/me')

    const headers = fetchMock.mock.calls[0][1].headers
    expect(headers['X-Lgw-Dev-User']).toBe('alice')
    expect(headers['X-Lgw-Dev-Name']).toBe('Alice%20la%20Louve')
  })

  it('turns problem details into an ApiError', async () => {
    fetchMock.mockReturnValueOnce(answer(409, { title: 'Event rejected', detail: 'barn is full' }))

    const error = await request('POST', '/api/games/g1/moves', { destination: 'barn' }).catch((e) => e)

    expect(error).toBeInstanceOf(ApiError)
    expect(error.status).toBe(409)
    expect(error.message).toBe('barn is full')
  })

  it('returns null for an empty answer', async () => {
    fetchMock.mockReturnValueOnce(answer(204))
    expect(await request('POST', '/api/lobbies/l1/leave')).toBeNull()
  })

  it('reports an unreachable server', async () => {
    fetchMock.mockReturnValueOnce(Promise.reject(new TypeError('Failed to fetch')))
    const error = await request('GET', '/api/me').catch((e) => e)
    expect(error.status).toBe(0)
  })
})

describe('readCookie', () => {
  it('reads one cookie among others', () => {
    expect(readCookie('XSRF-TOKEN', 'a=1; XSRF-TOKEN=x%2By; b=2')).toBe('x+y')
    expect(readCookie('missing', 'a=1')).toBeNull()
  })
})
