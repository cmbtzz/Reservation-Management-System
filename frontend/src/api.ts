export function setSessionToken(token: string | null) {
  if (token) sessionStorage.setItem('rms.token', token)
  else { sessionStorage.removeItem('rms.token'); sessionStorage.removeItem('rms.role') }
  window.dispatchEvent(new Event('rms-session'))
}

export class ApiError extends Error {
  constructor(message: string, readonly status: number, readonly code: string,
              readonly traceId: string, readonly data: unknown) { super(message) }
}

export async function request(path: string, options: RequestInit = {}) {
  const headers = new Headers(options.headers)
  const token = sessionStorage.getItem('rms.token')
  if (token) headers.set('Authorization', 'Bearer ' + token)
  if (typeof options.body === 'string') headers.set('Content-Type', 'application/json')
  const response = await fetch('/api/v1/' + path.replace(/^\/+/, ''), { ...options, headers })
  if (response.status === 401 && sessionStorage.getItem('rms.token') === token) setSessionToken(null)
  if (!response.ok) {
    const result = await response.json().catch(() => null)
    throw new ApiError(result?.message || '服务暂不可用，请稍后重试。', response.status,
      result?.code, result?.traceId, result?.data)
  }
  return response
}

export async function api<T>(path: string, options: RequestInit = {}): Promise<T> {
  const response = await request(path, options)
  return (await response.json()).data
}

export function save<T>(path:string, body?:unknown, method='POST') {
  return api<T>(path, { method, body: JSON.stringify(body) })
}
export function errorText(e:unknown) {
  return e instanceof Error && !(e instanceof TypeError) ? e.message : '连接失败，请检查网络后重试'
}
