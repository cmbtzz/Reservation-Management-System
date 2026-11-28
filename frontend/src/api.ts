interface Envelope<T> {
  code: string
  message: string
  data: T
  traceId: string
}

export function setSessionToken(token: string | null) {
  if (token) sessionStorage.setItem('rms.token', token)
  else { sessionStorage.removeItem('rms.token'); sessionStorage.removeItem('rms.role') }
  window.dispatchEvent(new Event('rms-session'))
}

export class ApiError extends Error {
  constructor(message: string, readonly status: number, readonly code: string, readonly traceId: string) {
    super(message)
  }
}

export async function api<T>(path: string, options: RequestInit = {}): Promise<T> {
  const headers = new Headers(options.headers)
  const token = sessionStorage.getItem('rms.token')
  if (token) headers.set('Authorization', 'Bearer ' + token)
  if (typeof options.body === 'string') headers.set('Content-Type', 'application/json')
  const response = await fetch('/api/v1/' + path.replace(/^\/+/, ''), { ...options, headers })
  if (response.status === 401) setSessionToken(null)
  if (!response.headers.get('content-type')?.includes('application/json')) {
    throw new ApiError('服务暂不可用，请稍后重试。', response.status, 'INVALID_RESPONSE', '')
  }
  const result: Envelope<T> = await response.json()
  if (!response.ok) throw new ApiError(result.message, response.status, result.code, result.traceId)
  return result.data
}
