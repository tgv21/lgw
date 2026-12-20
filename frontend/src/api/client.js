// HTTP client of the backend REST API.
//
// - The session is the backend's cookie (JSESSIONID): every request sends the cookies.
// - Spring Security's CSRF protection: for POST/PUT/DELETE, the value of the XSRF-TOKEN cookie goes back
//   in the X-XSRF-TOKEN header.
// - Dev login (backend `dev` profile): the player is named by the X-Lgw-Dev-User header, see devUser.
// - Errors are application/problem+json: they become an ApiError with the backend's `detail`.

import { devUser } from '../auth/devUser.js'

export class ApiError extends Error {
  /**
   * @param {number} status HTTP status
   * @param {string} title  short title of the problem
   * @param {string} detail reason given by the backend (or the core)
   */
  constructor(status, title, detail) {
    super(detail || title || `HTTP ${status}`)
    this.name = 'ApiError'
    this.status = status
    this.title = title
    this.detail = detail
  }
}

/** Value of a cookie of the page, or null. */
export function readCookie(name, cookies = document.cookie) {
  for (const part of cookies.split(';')) {
    const [key, ...value] = part.trim().split('=')
    if (key === name) {
      return decodeURIComponent(value.join('='))
    }
  }
  return null
}

const UNSAFE = new Set(['POST', 'PUT', 'PATCH', 'DELETE'])

/**
 * Sends a request to the backend.
 *
 * @param {string} method
 * @param {string} path   path starting with /api
 * @param {object} [body] sent as JSON
 * @returns {Promise<any>} the JSON answer, or null for an empty one (204)
 */
export async function request(method, path, body) {
  const headers = { Accept: 'application/json' }
  if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
  }
  if (UNSAFE.has(method)) {
    const csrf = readCookie('XSRF-TOKEN')
    if (csrf) {
      headers['X-XSRF-TOKEN'] = csrf
    }
  }
  const dev = devUser.get()
  if (dev) {
    headers['X-Lgw-Dev-User'] = dev.id
    headers['X-Lgw-Dev-Name'] = encodeURIComponent(dev.name)
  }

  let response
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
    throw new ApiError(response.status, data?.title ?? response.statusText, data?.detail ?? data?.title ?? '')
  }
  return data
}

function parseJson(text) {
  try {
    return JSON.parse(text)
  } catch {
    return null
  }
}

export const http = {
  get: (path) => request('GET', path),
  post: (path, body) => request('POST', path, body),
  put: (path, body) => request('PUT', path, body),
}
