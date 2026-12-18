import React, { useState } from 'react';
import { CheckCircle2, Database, Globe, Plus } from 'lucide-react';
import Modal from '../Modal';
import type { MissingConnection } from '../../services/flows';
import type { FlowConnection } from '../../types';
import { ConnectionForm, fromExported } from './ConnectionField';
import { input, primary } from './ui';

/**
 * The connections an imported file names that do not exist here: each is set to an existing connection of the same
 * type, or created from what the file has, typing only the secret. Import is offered once all are set (design D8).
 */
const ImportConnections: React.FC<{
  fileName: string;
  missing: MissingConnection[];
  connections: FlowConnection[];
  busy: boolean;
  error: string | null;
  onImport: (chosen: Record<string, string>) => void;
  onCreated: (c: FlowConnection) => void;
  onCancel: () => void;
}> = ({ fileName, missing, connections, busy, error, onImport, onCreated, onCancel }) => {
  const [chosen, setChosen] = useState<Record<string, string>>({});
  const [creating, setCreating] = useState<MissingConnection | null>(null);
  const ready = missing.every((m) => chosen[m.ref]);

  return (
    <Modal
      isOpen
      onClose={onCancel}
      title="Connections to set up"
      footer={
        <div className="flex items-center gap-2">
          <div className="flex-1 min-w-0">{error && <p role="alert" className="text-sm text-red-400">{error}</p>}</div>
          <button type="button" onClick={onCancel} className="px-4 py-2 text-sm text-gray-400 hover:text-white">Cancel</button>
          <button type="button" onClick={() => onImport(chosen)} disabled={!ready || busy} className={primary}>
            {busy ? 'Importing…' : 'Import'}
          </button>
        </div>
      }
    >
      <p className="text-sm text-gray-300 mb-3">
        <span className="font-mono">{fileName}</span> uses {missing.length === 1 ? 'a connection' : 'connections'} that this server does not have.
        Pick one of yours, or create it from the file: host, user and the rest come filled; type only the password or token.
      </p>
      <ul className="space-y-2">
        {missing.map((m) => {
          const same = connections.filter((c) => c.type === m.type);
          const picked = connections.find((c) => c.id === chosen[m.ref]);
          const where = m.exported?.postgres ? `${m.exported.postgres.host}:${m.exported.postgres.port}/${m.exported.postgres.database}`
            : m.exported?.http?.base_url ?? 'no details in the file';
          return (
            <li key={m.ref} className="rounded-md border border-[#2d2d2d] bg-[#151515] p-3">
              <div className="flex items-center gap-2 text-sm">
                {m.type === 'postgres' ? <Database className="w-4 h-4 text-sky-400" /> : <Globe className="w-4 h-4 text-violet-400" />}
                <span className="font-medium text-gray-100">{m.name}</span>
                <span className="text-xs text-gray-500">{m.type === 'postgres' ? 'Postgres' : 'HTTP'} · {where}</span>
                {picked && <CheckCircle2 className="ml-auto w-4 h-4 text-emerald-400" aria-label="Set" />}
              </div>
              <p className="mt-0.5 text-[11px] text-gray-500">Used by {m.nodes.join(', ')}</p>
              <div className="mt-2 flex items-center gap-2">
                <select
                  aria-label={`Connection for ${m.name}`}
                  className={`${input} flex-1`}
                  value={chosen[m.ref] ?? ''}
                  onChange={(e) => setChosen((prev) => ({ ...prev, [m.ref]: e.target.value }))}
                >
                  <option value="">{same.length ? 'Use an existing connection…' : 'No connection of this type yet'}</option>
                  {same.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
                </select>
                <button type="button" onClick={() => setCreating(m)} className="inline-flex items-center gap-1 px-3 py-2 text-xs rounded-md border border-[#3d3d3d] text-gray-200 hover:bg-[#262626]">
                  <Plus className="w-3.5 h-3.5" />Create
                </button>
              </div>
            </li>
          );
        })}
      </ul>
      {creating && (
        <ConnectionForm
          kind={creating.type}
          connection={null}
          initial={fromExported(creating)}
          note={creating.exported?.postgres || creating.exported?.http
            ? 'Filled from the file. Check the fields and type the secret, which files never carry.'
            : 'This file names only the connection: fill in the rest.'}
          onClose={() => setCreating(null)}
          onSaved={(saved) => {
            onCreated(saved);
            setChosen((prev) => ({ ...prev, [creating.ref]: saved.id }));
            setCreating(null);
          }}
        />
      )}
    </Modal>
  );
};

export default ImportConnections;
