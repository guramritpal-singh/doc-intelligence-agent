'use client'
import { X } from 'lucide-react'

export default function SourceModal({ source, onClose }) {
  if (!source) return null
  return (
    <div className="fixed inset-y-0 right-0 w-96 bg-white border-l shadow-xl p-4 overflow-y-auto">
      <div className="flex items-center justify-between mb-3">
        <h3 className="font-semibold text-sm truncate">[{source.ref}] {source.filename}</h3>
        <button onClick={onClose}><X size={16} /></button>
      </div>
      <p className="text-xs text-slate-400 mb-2">Chunk {source.chunkIndex}</p>
      <p className="text-sm whitespace-pre-wrap">{source.text}</p>
    </div>
  )
}
