// All backend calls live here: components never build URLs themselves.
export const API = process.env.NEXT_PUBLIC_API_URL || 'http://localhost:8080'

export async function listDocuments() {
  const res = await fetch(`${API}/api/documents`)
  if (!res.ok) throw new Error(res.statusText)
  return res.json()
}

export async function uploadDocument(file) {
  const body = new FormData()
  body.append('file', file)
  const res = await fetch(`${API}/api/documents/upload`, { method: 'POST', body })
  const data = await res.json().catch(() => ({}))
  if (!res.ok) throw new Error(data.error || res.statusText)
  return data
}

// Minimal SSE reader over fetch (EventSource would auto-reconnect when the stream ends).
// handlers: { step, token, source, error, done } each receive the parsed JSON payload.
export async function streamChat(question, handlers, signal) {
  const res = await fetch(`${API}/api/chat/stream?question=${encodeURIComponent(question)}`, { signal })
  const reader = res.body.getReader()
  const decoder = new TextDecoder()
  let buf = ''
  for (;;) {
    const { done, value } = await reader.read()
    if (done) break
    buf += decoder.decode(value, { stream: true })
    let idx
    while ((idx = buf.search(/\r?\n\r?\n/)) >= 0) {
      const raw = buf.slice(0, idx)
      buf = buf.slice(idx).replace(/^\r?\n\r?\n/, '')
      let event = 'message'
      const data = []
      for (const line of raw.split(/\r?\n/)) {
        if (line.startsWith('event:')) event = line.slice(6).trim()
        else if (line.startsWith('data:')) data.push(line.slice(5).replace(/^ /, ''))
      }
      try { handlers[event]?.(JSON.parse(data.join('\n'))) } catch { /* ignore malformed event */ }
    }
  }
}
