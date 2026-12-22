// HTTP client of the backend REST API.
//
// - The session is the backend's cookie (JSESSIONID): every request sends the cookies.
// - Spring Security's CSRF protection: for POST/PUT/DELETE, the value of the XSRF-TOKEN cookie goes back
//   in the X-XSRF-TOKEN header.
// - Dev login (backend `dev` profile): the player is named by the X-Lgw-Dev-User header, see devUser.
// - Errors are application/problem+json: they become an ApiError with the backend's `detail`.

import { devUser } from '../auth/devUser'

export type HttpMethod = 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'

export class ApiError extends Error {
  /** HTTP status; 0 when the server could not be reached. */
  readonly status: number
  /** Short title of the problem. */
  readonly title: string
  /** Reason given by the backend (or the core). */
  readonly detail: string
  /** Fields of the request the backend refused, and why (field name → reason), for a 400; empty otherwise. */
  readonly fields: Record<string, string>

  constructor(status: number, title: string, detail: string, fields: Record<string, string> = {}) {
    super(detail || title || `HTTP ${status}`)
    this.name = 'ApiError'
    this.status = status
    this.title = title
    this.detail = detail
    this.fields = fields
  }
}

/** Value of a cookie of the page, or null. */
export function readCookie(name: string, cookies: string = document.cookie): string | null {
  for (const part of cookies.split(';')) {
    const [key, ...value] = part.trim().split('=')
    if (key === name) {
      return decodeURIComponent(value.join('='))
    }
  }
  return null
}

/** Headers naming the dev player (dev login), if one is chosen in this tab. */
export function devHeaders(): Record<string, string> {
  const dev = devUser.get()
  return dev ? { 'X-Lgw-Dev-User': dev.id, 'X-Lgw-Dev-Name': encodeURIComponent(dev.name) } : {}
}

const UNSAFE = new Set<HttpMethod>(['POST', 'PUT', 'PATCH', 'DELETE'])

interface ProblemDetail {
  title?: string
  detail?: string
  fields?: Record<string, string>
}

/**
 * Sends a request to the backend.
 *
 * @param path path starting with /api
 * @param body sent as JSON
 * @returns the JSON answer, or null for an empty one (204)
 */
export async function request<T = unknown>(method: HttpMethod, path: string, body?: unknown): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json', ...devHeaders() }
  if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
  }
  if (UNSAFE.has(method)) {
    const csrf = readCookie('XSRF-TOKEN')
    if (csrf) {
      headers['X-XSRF-TOKEN'] = csrf
    }
  }

  let response: Response
  try {
    response = await fetch(path, {
      method,
      headers,
      credentials: 'same-origin',
      body: body === undefined ? undefined : JSON.stringify(body),
    })
  } catch {
    throw new ApiError(0, 'Serveur injoignable', 'Le serveur ne répond pas. Est-il démarré ?')
  }

  const text = await response.text()
  const data = text ? parseJson(text) : null
  if (!response.ok) {
    const problem = (data ?? {}) as ProblemDetail
    throw new ApiError(response.status, problem.title ?? response.statusText, problem.detail ?? problem.title ?? '', problem.fields ?? {})
  }
  return data as T
}

function parseJson(text: string): unknown {
  try {
    return JSON.parse(text)
  } catch {
    return null
  }
}

export const http = {
  get: <T>(path: string) => request<T>('GET', path),
  post: <T>(path: string, body?: unknown) => request<T>('POST', path, body),
  put: <T>(path: string, body?: unknown) => request<T>('PUT', path, body),
}
