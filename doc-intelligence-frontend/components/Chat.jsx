'use client'
import { useEffect, useRef, useState } from 'react'
import ReactMarkdown from 'react-markdown'
import { Send, Loader2, BookOpen } from 'lucide-react'
import { streamChat } from '../lib/api'

export default function Chat({ onSourceClick }) {
  const [messages, setMessages] = useState([]) // {role, text, steps[], sources[]}
  const [input, setInput] = useState('')
  const [busy, setBusy] = useState(false)
  const bottom = useRef(null)
  useEffect(() => { bottom.current?.scrollIntoView({ behavior: 'smooth' }) }, [messages])

  const patchLast = fn => setMessages(m => m.map((x, i) => i === m.length - 1 ? fn(x) : x))

  async function send() {
    const q = input.trim()
    if (!q || busy) return
    setInput('')
    setBusy(true)
    setMessages(m => [...m, { role: 'user', text: q }, { role: 'assistant', text: '', steps: [], sources: [] }])
    try {
      await streamChat(q, {
        step: s => patchLast(x => ({ ...x, steps: [...x.steps, s] })),
        token: t => patchLast(x => ({ ...x, text: x.text + t })),
        source: s => patchLast(x => ({ ...x, sources: [...x.sources, s] })),
        error: e => patchLast(x => ({ ...x, text: x.text + `\n\n**Error:** ${e}` })),
      })
    } catch (e) {
      patchLast(x => ({ ...x, text: x.text + `\n\n**Error:** ${e.message}` }))
    } finally {
      setBusy(false)
    }
  }

  return (
    <>
      <div className="flex-1 overflow-y-auto p-6 space-y-4">
        {messages.length === 0 && <p className="text-slate-400">Upload documents, then ask a question.</p>}
        {messages.map((m, i) => m.role === 'user' ? (
          <div key={i} className="ml-auto max-w-2xl rounded-lg bg-blue-600 text-white px-4 py-2">{m.text}</div>
        ) : (
          <div key={i} className="max-w-2xl rounded-lg bg-white border px-4 py-3">
            {m.steps.length > 0 && (
              <ul className="mb-2 text-xs text-slate-500 space-y-0.5">
                {m.steps.map((s, j) => <li key={j}>• {s}</li>)}
              </ul>
            )}
            <div className="text-sm leading-relaxed whitespace-pre-wrap"><ReactMarkdown>{m.text}</ReactMarkdown></div>
            {m.sources.length > 0 && (
              <div className="mt-3 flex flex-wrap gap-2">
                {m.sources.map((s, j) => (
                  <button key={j} onClick={() => onSourceClick(s)}
                          className="flex items-center gap-1 text-xs rounded border px-2 py-1 hover:bg-slate-50">
                    <BookOpen size={12} /> [{s.ref}] {s.filename}
                  </button>
                ))}
              </div>
            )}
          </div>
        ))}
        <div ref={bottom} />
      </div>
      <form onSubmit={e => { e.preventDefault(); send() }} className="border-t bg-white p-4 flex gap-2">
        <input value={input} onChange={e => setInput(e.target.value)} placeholder="Ask about your documents..."
               className="flex-1 rounded border px-3 py-2 outline-none focus:ring-2 focus:ring-blue-500" />
        <button disabled={busy} className="rounded bg-blue-600 text-white px-4 disabled:opacity-50">
          {busy ? <Loader2 className="animate-spin" size={18} /> : <Send size={18} />}
        </button>
      </form>
    </>
  )
}
