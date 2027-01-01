let onUnauthorized = null

export function setUnauthorizedHandler(fn) {
  onUnauthorized = fn
}

export async function api(path, opts = {}) {
  const { method = 'GET', body } = opts
  const res = await fetch(`api/${path}`, {
    method,
    credentials: 'same-origin',
    headers: body !== undefined ? { 'Content-Type': 'application/json' } : undefined,
    body: body !== undefined ? JSON.stringify(body) : undefined
  })
  let data = null
  try {
    data = await res.json()
  } catch (e) {
    data = null
  }
  if (res.status === 401) {
    if (onUnauthorized) onUnauthorized()
    const err = new Error('未登录')
    err.status = 401
    throw err
  }
  if (!res.ok) {
    const err = new Error((data && data.error) || `请求失败 (${res.status})`)
    err.status = res.status
    throw err
  }
  return data
}