import React, { useEffect, useState } from 'react';
import { AlertTriangle } from 'lucide-react';
import { apiService } from '../services/api';
import { cannotLink, chunksOf, limitNotice, searches } from '../services/knowledge';
import type { KnowledgeBase, KnowledgeStatus } from '../types';

interface Props {
  chosen: string[];
  /** The tools JSON of the editor: file_search is there, with its options. */
  tools: string;
  onChange: (ids: string[]) => void;
  onTurnOn: () => void;
}

/** The knowledge bases of an assistant, in its editor. */
const KnowledgeSection: React.FC<Props> = ({ chosen, tools, onChange, onTurnOn }) => {
  const [status, setStatus] = useState<KnowledgeStatus | null>(null);
  const [bases, setBases] = useState<KnowledgeBase[] | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let alive = true;
    (async () => {
      try {
        const current = await apiService.getKnowledgeStatus();
        const list = current.available ? await apiService.listKnowledgeBases() : [];
        if (!alive) return;
        setStatus(current);
        setBases(list);
      } catch (err) {
        if (alive) setError(err instanceof Error && err.message ? err.message : 'Failed to load the knowledge bases.');
      }
    })();
    return () => {
      alive = false;
    };
  }, []);

  if (error) return <p className="text-xs text-red-400">{error}</p>;
  if (!status || !bases) return <p className="text-xs text-gray-500">Loading the knowledge bases…</p>;
  if (!status.available) return <p className="text-xs text-gray-500">{status.reason}</p>;
  if (bases.length === 0) return <p className="text-xs text-gray-500">No bases yet. Create one in Knowledge, on the top of the chat.</p>;

  const on = searches(tools);
  // A base deleted after the assistant was loaded is not on the list, so it could not be unticked: it leaves with the next change
  const existing = chosen.filter((id) => bases.some((b) => b.id === id));
  const chunks = chunksOf(bases, chosen);
  const notice = limitNotice(chunks, status);
  return (
    <div className="space-y-2">
      <p className="text-[11px] text-gray-500">
        Documents the model searches before answering. Whoever talks to this assistant can get what is in them: do not link internal documents to a public channel.
      </p>
      <ul className="space-y-1.5">
        {bases.map((base) => {
          const reason = on === null ? 'Fix the tools JSON to change the bases.' : cannotLink(base, bases, existing);
          return (
            <li key={base.id}>
              <label className={`flex items-start gap-2 text-xs ${reason ? 'opacity-60' : 'cursor-pointer'}`}>
                <input
                  type="checkbox"
                  className="mt-0.5 accent-emerald-500"
                  disabled={reason !== null}
                  checked={chosen.includes(base.id)}
                  onChange={(e) => onChange(e.target.checked ? [...existing, base.id] : existing.filter((id) => id !== base.id))}
                />
                <span className="min-w-0">
                  <span className="text-gray-200">{base.name}</span>
                  <span className="text-gray-500"> · {base.documents.completed} document{base.documents.completed === 1 ? '' : 's'} · {base.chunks.toLocaleString('en-US')} chunks</span>
                  {reason && <span className="block text-[11px] text-gray-500">{reason}</span>}
                </span>
              </label>
            </li>
          );
        })}
      </ul>
      {chosen.length > 0 && (
        <p className="text-[11px] text-gray-500">
          Chosen: {chunks.toLocaleString('en-US')} of {status.max_chunks_per_assistant.toLocaleString('en-US')} chunks.
        </p>
      )}
      {notice && (
        <p role="note" className="flex items-start gap-2 rounded-md border border-amber-500/40 bg-amber-500/10 px-3 py-2 text-xs text-amber-300">
          <AlertTriangle size={14} className="mt-0.5 shrink-0" />
          {notice} A base that passes the limit cannot be added.
        </p>
      )}
      {chosen.length > 0 && on === false && (
        <p className="text-xs text-amber-300">
          The bases are linked, but the search is off: the tools have no file_search.{' '}
          <button type="button" onClick={onTurnOn} className="underline hover:text-white">Turn it on</button>
        </p>
      )}
    </div>
  );
};

export default KnowledgeSection;
