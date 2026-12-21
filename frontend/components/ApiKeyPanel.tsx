import React, { useEffect, useRef, useState } from 'react';
import { Copy, Eye, EyeOff, KeyRound } from 'lucide-react';
import { apiService } from '../services/api';

export const API_DOCS_URL = 'https://moises-paschoalick.github.io/ai-agent-server/docs/';

/** The playground key, hidden until asked, to call the API from curl, scripts and the API docs. */
const ApiKeyPanel: React.FC = () => {
  const [key, setKey] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [shown, setShown] = useState(false);
  const [copied, setCopied] = useState(false);
  const input = useRef<HTMLInputElement>(null);

  useEffect(() => {
    apiService.getPlaygroundKey().then((r) => setKey(r.key), (e) => setError((e as Error).message));
  }, []);

  const copy = async () => {
    if (!key) return;
    try {
      await navigator.clipboard.writeText(key);
      setCopied(true);
      setTimeout(() => setCopied(false), 1500);
    } catch {
      // no clipboard outside https and localhost: show and select it for Ctrl+C
      setShown(true);
      setTimeout(() => input.current?.select(), 0);
    }
  };

  return (
    <section className="space-y-2">
      <div className="flex items-center space-x-2">
        <KeyRound className="w-3.5 h-3.5 text-gray-400" />
        <h3 className="text-xs font-semibold text-gray-400 uppercase tracking-wider">API key</h3>
      </div>
      <p className="text-[10px] text-gray-500">
        The playground's key. Use it as <code>Authorization: Bearer &lt;key&gt;</code> in curl, scripts and the{' '}
        <a href={API_DOCS_URL} target="_blank" rel="noreferrer" className="text-emerald-500 hover:underline">API docs</a>. Anyone with it uses this server: keep it private.
      </p>
      {error ? (
        <p className="text-[10px] text-red-400">{error}</p>
      ) : (
        <div className="flex items-center gap-1">
          <input
            ref={input}
            readOnly
            aria-label="API key"
            type={shown ? 'text' : 'password'}
            value={key ?? ''}
            placeholder="Loading…"
            className="flex-1 min-w-0 bg-[#212121] border border-[#2d2d2d] rounded-md px-2 py-1.5 text-xs font-mono outline-none"
          />
          <button type="button" onClick={() => setShown((s) => !s)} disabled={!key} title={shown ? 'Hide' : 'Show'}
            className="p-1.5 rounded text-gray-400 hover:bg-[#2d2d2d] disabled:opacity-40">
            {shown ? <EyeOff className="w-3.5 h-3.5" /> : <Eye className="w-3.5 h-3.5" />}
          </button>
          <button type="button" onClick={copy} disabled={!key} title="Copy"
            className="flex items-center gap-1 px-2 py-1.5 rounded text-xs text-emerald-500 hover:bg-[#2d2d2d] disabled:opacity-40">
            <Copy className="w-3.5 h-3.5" />{copied ? 'Copied' : 'Copy'}
          </button>
        </div>
      )}
    </section>
  );
};

export default ApiKeyPanel;
