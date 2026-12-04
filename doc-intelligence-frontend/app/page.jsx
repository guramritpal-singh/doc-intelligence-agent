'use client'
import { useState } from 'react'
import Uploader from '../components/Uploader'
import Chat from '../components/Chat'
import SourceModal from '../components/SourceModal'

export default function Page() {
  const [source, setSource] = useState(null)
  return (
    <div className="h-screen flex">
      <aside className="w-80 border-r bg-white p-4 overflow-y-auto">
        <h1 className="text-lg font-semibold mb-4">Document Intelligence</h1>
        <Uploader />
      </aside>
      <main className="flex-1 flex flex-col">
        <Chat onSourceClick={setSource} />
      </main>
      <SourceModal source={source} onClose={() => setSource(null)} />
    </div>
  )
}
