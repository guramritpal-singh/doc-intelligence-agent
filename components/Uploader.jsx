'use client'
import { useEffect, useRef, useState } from 'react'
import { UploadCloud, FileText, Loader2, CheckCircle2, AlertCircle } from 'lucide-react'
import { listDocuments, uploadDocument } from '../lib/api'

export default function Uploader() {
  const [docs, setDocs] = useState([])
  const [uploads, setUploads] = useState([]) // {name, status: uploading|done|error, message}
  const input = useRef(null)

  const refresh = () => listDocuments().then(setDocs).catch(() => {})
  useEffect(() => { refresh() }, [])

  async function upload(files) {
    for (const file of files) {
      setUploads(u => [...u, { name: file.name, status: 'uploading' }])
      try {
        await uploadDocument(file)
        setUploads(u => u.map(x => x.name === file.name ? { ...x, status: 'done' } : x))
        refresh()
      } catch (e) {
        setUploads(u => u.map(x => x.name === file.name ? { ...x, status: 'error', message: e.message } : x))
      }
    }
  }

  return (
    <div>
      <div
        onDragOver={e => e.preventDefault()}
        onDrop={e => { e.preventDefault(); upload([...e.dataTransfer.files]) }}
        onClick={() => input.current.click()}
        className="border-2 border-dashed rounded-lg p-6 text-center cursor-pointer hover:bg-slate-50"
      >
        <UploadCloud className="mx-auto mb-2 text-slate-400" />
        <p className="text-sm text-slate-600">Drop PDF / TXT files or click</p>
        <input ref={input} type="file" multiple accept=".pdf,.txt" hidden
               onChange={e => { upload([...e.target.files]); e.target.value = '' }} />
      </div>

      <ul className="mt-3 space-y-1 text-sm">
        {uploads.map((u, i) => (
          <li key={i} className="flex items-center gap-2">
            {u.status === 'uploading' && <Loader2 size={14} className="animate-spin" />}
            {u.status === 'done' && <CheckCircle2 size={14} className="text-green-600" />}
            {u.status === 'error' && <AlertCircle size={14} className="text-red-600" />}
            <span className="truncate">{u.name}</span>
            {u.message && <span className="text-red-600 text-xs">{u.message}</span>}
          </li>
        ))}
      </ul>

      <h2 className="mt-6 mb-2 text-xs font-semibold uppercase text-slate-500">Library</h2>
      <ul className="space-y-1 text-sm">
        {docs.map(d => (
          <li key={d.id} className="flex items-center gap-2">
            <FileText size={14} className="text-slate-400" />
            <span className="truncate">{d.filename}</span>
            <span className="ml-auto text-xs text-slate-400">{d.chunk_count} chunks</span>
          </li>
        ))}
        {docs.length === 0 && <li className="text-slate-400">No documents yet</li>}
      </ul>
    </div>
  )
}
