import React from 'react';
import { ExternalLink, FileText, Mic } from 'lucide-react';
import { MessageFile } from '../types';
import AudioPlayer from './AudioPlayer';

/** Audio and PDF of a message: the original and, folded, the text the assistant got from it. */
const MessageFiles: React.FC<{ files: MessageFile[] }> = ({ files }) => (
  <div className="space-y-2">
    {files.map((f, i) => (
      <div key={i} className="p-2.5 rounded-lg bg-black/30 border border-blue-500/20 text-left">
        <div className="flex flex-wrap items-center gap-2 text-xs">
          {f.type === 'audio' ? <Mic className="w-4 h-4 text-violet-300" aria-hidden /> : <FileText className="w-4 h-4 text-red-300" aria-hidden />}
          <span className="min-w-0 break-all">{f.name}</span>
          {f.url && f.type === 'audio' && <AudioPlayer src={f.url} />}
          {f.url && f.type === 'document' && (
            <a href={f.url} target="_blank" rel="noreferrer" className="inline-flex items-center gap-1 text-blue-300 hover:text-white">
              Open<ExternalLink className="w-3 h-3" />
            </a>
          )}
        </div>
        {f.text && (
          <details className="mt-1.5 text-xs text-gray-400">
            <summary className="cursor-pointer hover:text-gray-200">
              {f.type === 'audio' ? 'Transcription' : 'Extracted text'} · {f.text.length.toLocaleString()} characters
            </summary>
            <p className="mt-1.5 max-h-72 overflow-y-auto whitespace-pre-wrap break-words text-gray-300">{f.text}</p>
          </details>
        )}
      </div>
    ))}
  </div>
);

export default MessageFiles;
