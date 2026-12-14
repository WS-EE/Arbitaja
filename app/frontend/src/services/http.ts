import axios from 'axios'

const stripTrailingSlashes = (value = '') => value.replace(/\/+$/, '')
const stripLeadingSlashes = (value = '') => value.replace(/^\/+/, '')

const buildBaseUrl = (baseUrl = '', apiEndpoint = '') => {
  const normalizedBase = stripTrailingSlashes(baseUrl)
  const normalizedEndpoint = stripLeadingSlashes(apiEndpoint)

  if (!normalizedBase && !normalizedEndpoint) {
    return ''
  }

  if (!normalizedBase) {
    return `/${normalizedEndpoint}`
  }

  if (!normalizedEndpoint) {
    return normalizedBase
  }

  return `${normalizedBase}/${normalizedEndpoint}`
}

export const API_BASE_URL = buildBaseUrl(
  import.meta.env.VITE_APP_BASE_URL,
  import.meta.env.VITE_APP_API_ENDPOINT
)

export const api = axios.create({
  baseURL: API_BASE_URL,
  withCredentials: true,
  headers: {
    post: { 'Content-Type': 'application/json' },
    put: { 'Content-Type': 'application/json' },
  },
})



/** What the app does when the server answers 401: see `onUnauthorized`. */
type UnauthorizedHandler = () => void
let unauthorizedHandler: UnauthorizedHandler | null = null

/**
 * Registers what happens when a request gets 401 (`main.ts`): the session ended on the server (an admin reset the
 * password, renamed the user or turned off their login, spec 0016) or it expired. A failed login is a 401 too, and is
 * left to the login page, and a 401 from `/logout` (the session already ended) to the logout button. The request still fails as usual; `apiClient` turns it into `{ success: false }`.
 */
export const onUnauthorized = (handler: UnauthorizedHandler) => {
  unauthorizedHandler = handler
}

api.interceptors.response.use(undefined, (error) => {
  const url = axios.isAxiosError(error) ? error.config?.url ?? '' : ''
  if (axios.isAxiosError(error) && error.response?.status === 401
      && !url.endsWith('/login-user') && !url.endsWith('/logout')) {
    unauthorizedHandler?.()
  }
  return Promise.reject(error)
})
