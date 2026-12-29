import React, { useCallback, useEffect, useState } from 'react';
import { ArrowLeft, Loader2, Pencil, Plug, Plus, RefreshCw, Trash2 } from 'lucide-react';
import { ApiError, apiService } from '../services/api';
import { MCP_AUTH, MCP_PRESETS, McpForm, canConnect, mcpBody, needsSecret, noChanges, toMcpForm } from '../services/mcp';
import type { McpAuthType, McpChanges, McpServer, McpTool } from '../types';
import { useConfirm } from './ConfirmDialog';
import { ToolTag } from './McpSection';
import Modal from './Modal';

const inputClass = 'w-full bg-[#212121] text-gray-200 border border-[#2d2d2d] rounded-md px-3 py-2 focus:ring-1 focus:ring-emerald-500 outline-none text-sm';
const smallButton = 'inline-flex items-center gap-1.5 rounded-md border border-[#2d2d2d] px-2.5 py-1.5 text-xs text-gray-300 hover:bg-[#2d2d2d] hover:text-white disabled:opacity-50';
const highlighted = 'inline-flex items-center rounded-md border border-teal-500/40 bg-teal-500/10 px-4 py-2 text-sm font-medium text-teal-300 hover:bg-teal-500/20';
const mainButton = 'inline-flex items-center gap-1.5 rounded-md bg-emerald-600 px-3 py-1.5 text-xs font-medium text-white hover:bg-emerald-500 disabled:opacity-50';

const messageOf = (err: unknown, fallback: string) => (err instanceof Error && err.message ? err.message : fallback);
const toolCount = (n: number) => `${n} tool${n === 1 ? '' : 's'}`;
const changesOf = (err: unknown): McpChanges | null =>
  err instanceof ApiError ? err.changes : null;

const ToolLine: React.FC<{ tool: McpTool }> = ({ tool }) => (
  <>
    <span className="flex flex-wrap items-center gap-2">
      <span className="font-mono text-sm text-gray-100 break-all">{tool.name}</span>
      <ToolTag tool={tool} />
    </span>
    {tool.description && <span className="mt-0.5 block whitespace-pre-wrap break-words text-xs text-gray-400">{tool.description}</span>}
    {!tool.available && <span className="mt-0.5 block text-xs text-amber-300">{tool.reason}</span>}
  </>
);

/** What changed in the service, before it is accepted. */
const ChangeList: React.FC<{ changes: McpChanges }> = ({ changes }) => (
  <div className="space-y-3">
    {changes.changed.map((c) => (
      <div key={c.name} className="rounded-md border border-amber-500/40 p-3">
        <p className="text-xs text-amber-300">Changed · <span className="font-mono">{c.name}</span></p>
        <div className="mt-2 grid gap-3 md:grid-cols-2">
          {([['Before', c.before], ['After', c.after]] as const).map(([label, tool]) => (
            <div key={label} className="min-w-0">
              <p className="text-[11px] font-semibold uppercase tracking-wider text-gray-500">{label}</p>
              <ToolLine tool={tool} />
              {JSON.stringify(c.before.parameters) !== JSON.stringify(c.after.parameters) && (
                <pre className="mt-1 max-h-48 overflow-auto rounded border border-[#2d2d2d] bg-[#0b0b0b] p-2 text-[11px] text-gray-400">{JSON.stringify(tool.parameters, null, 2)}</pre>
              )}
            </div>
          ))}
        </div>
      </div>
    ))}
    {changes.added.map((t) => (
      <div key={t.name} className="rounded-md border border-emerald-500/40 p-3"><p className="text-xs text-emerald-300">New</p><ToolLine tool={t} /></div>
    ))}
    {changes.removed.map((t) => (
      <div key={t.name} className="rounded-md border border-red-500/40 p-3"><p className="text-xs text-red-300">Removed</p><ToolLine tool={t} /></div>
    ))}
  </div>
);

/** Connect or edit a server. Errors stay here, with what was typed. */
const ServerForm: React.FC<{ server: McpServer | null; onClose: () => void; onSaved: (server: McpServer) => void }> = ({ server, onClose, onSaved }) => {
  const [preset, setPreset] = useState(MCP_PRESETS[0]);
  const [form, setForm] = useState<McpForm>(server ? toMcpForm(server) : MCP_PRESETS[0].form);
  const [error, setError] = useState<string | null>(null);
  const [changes, setChanges] = useState<McpChanges | null>(null);
  const [saving, setSaving] = useState(false);
  const set = (patch: Partial<McpForm>) => {
    setForm((f) => ({ ...f, ...patch }));
    setChanges(null);
  };

  const save = async () => {
    setSaving(true);
    setError(null);
    try {
      const body = mcpBody(form, changes?.digest);
      onSaved(server ? await apiService.updateMcpServer(server.id, body) : await apiService.createMcpServer(body));
    } catch (err) {
      setChanges(changesOf(err));
      setError(messageOf(err, 'Failed to connect.'));
      setSaving(false);
    }
  };

  return (
    <Modal isOpen onClose={onClose} closeOnEsc={false} title={server ? `Edit ${server.name}` : 'Connect an MCP server'} footer={
      <div className="flex items-center justify-end gap-3">
        {error && <p role="alert" className="min-w-0 flex-1 break-words text-xs text-red-400">{error}</p>}
        <button onClick={onClose} className="px-3 py-1.5 text-sm text-gray-400 hover:text-white">Cancel</button>
        <button onClick={save} disabled={saving || !canConnect(form, server)} className={mainButton}>
          {saving && <Loader2 className="w-3.5 h-3.5 animate-spin" />}
          {saving ? 'Connecting...' : changes ? 'Accept changes and save' : server ? 'Save changes' : 'Connect'}
        </button>
      </div>
    }>
      <div className="space-y-4">
        {!server && (
          <div>
            {([['tested', 'Tested'], ['example', 'Examples']] as const).map(([group, title]) => (
              <div key={group} className="mb-3">
                <p className="mb-1.5 text-[11px] font-semibold uppercase tracking-wider text-gray-500">{title}</p>
                <div className="flex flex-wrap gap-2">
                  {MCP_PRESETS.filter((p) => p.group === group || (group === 'example' && p.group === 'custom')).map((p) => (
                    <button key={p.id} type="button" aria-pressed={preset.id === p.id} onClick={() => { setPreset(p); set(p.form); setError(null); }}
                            className={`${group === 'tested' ? highlighted : smallButton} ${preset.id === p.id ? '!border-emerald-500 !text-white' : ''}`}>{p.label}</button>
                  ))}
                </div>
              </div>
            ))}
            <p className="mt-2 text-xs text-gray-500">{preset.note}</p>
          </div>
        )}
        <label className="block text-xs text-gray-400">
          Name
          <input className={`${inputClass} mt-1`} maxLength={100} value={form.name} onChange={(e) => set({ name: e.target.value })} />
        </label>
        <label className="block text-xs text-gray-400">
          URL
          <input className={`${inputClass} mt-1 font-mono`} value={form.url} onChange={(e) => set({ url: e.target.value })} placeholder="https://example.com/mcp" />
          <span className="text-[11px] text-gray-500">Do not put a key in the address: send it below, where it is kept encrypted.</span>
        </label>
        <label className="block text-xs text-gray-400">
          Authentication
          <select className={`${inputClass} mt-1`} value={form.authType} onChange={(e) => set({ authType: e.target.value as McpAuthType })}>
            {MCP_AUTH.map((a) => <option key={a.id} value={a.id}>{a.label}</option>)}
          </select>
        </label>
        {form.authType === 'header' && (
          <label className="block text-xs text-gray-400">
            Header
            <input className={`${inputClass} mt-1 font-mono`} value={form.headerName} onChange={(e) => set({ headerName: e.target.value })} placeholder="x-api-key" />
          </label>
        )}
        {form.authType !== 'none' && (
          <label className="block text-xs text-gray-400">
            {form.authType === 'bearer' ? 'Token' : 'Key'}
            <input type="password" autoComplete="new-password" className={`${inputClass} mt-1 font-mono`} value={form.secret} onChange={(e) => set({ secret: e.target.value })}
                   placeholder={needsSecret(form, server) ? '' : 'Leave empty to keep the current one'} />
            <span className="text-[11px] text-gray-500">
              {server?.auth.secret_set && needsSecret(form, server)
                ? 'The address changed: type it again, since the stored one is not sent to another address.'
                : 'Use one with as little access as possible: everyone who talks to the assistant uses it.'}
            </span>
          </label>
        )}
        {changes && <ChangeList changes={changes} />}
      </div>
    </Modal>
  );
};

const ServerDetail: React.FC<{ server: McpServer; onChanged: () => void; onEdit: () => void; onDelete: () => void }> = ({ server, onChanged, onEdit, onDelete }) => {
  const [changes, setChanges] = useState<McpChanges | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const run = async (action: () => Promise<void>) => {
    setBusy(true);
    setError(null);
    try {
      await action();
    } catch (err) {
      // It changed again since the check: the new changes take the place of the ones on the screen
      setChanges(changesOf(err));
      setError(messageOf(err, 'The request failed.'));
    }
    setBusy(false);
  };
  const check = () => run(async () => setChanges(await apiService.checkMcpServer(server.id)));
  const accept = () => run(async () => {
    await apiService.refreshMcpServer(server.id, changes!.digest);
    setChanges(null);
    onChanged();
  });

  return (
    <div className="space-y-4">
      <section className="rounded-lg border border-[#2d2d2d] bg-[#171717] p-4">
        <div className="flex flex-wrap items-start gap-2">
          <div className="min-w-0 flex-1">
            <h2 className="break-words text-base font-semibold text-white">{server.name}</h2>
            <p className="mt-1 break-all font-mono text-xs text-gray-400">{server.url}</p>
            <p className="mt-1 break-all text-xs text-gray-500">
              {MCP_AUTH.find((a) => a.id === server.auth.type)?.label}{server.auth.header_name && ` (${server.auth.header_name})`} · <span className="font-mono">{server.id}</span>
            </p>
          </div>
          <button onClick={onEdit} className={smallButton}><Pencil className="w-3.5 h-3.5" />Edit</button>
          <button onClick={onDelete} className={`${smallButton} hover:text-red-300`}><Trash2 className="w-3.5 h-3.5" />Delete</button>
        </div>
        <p className="mt-3 text-xs text-gray-400">
          {server.assistants.length
            ? <>Used by {server.assistants.map((a) => a.name || a.id).join(', ')}.</>
            : 'No assistant uses it yet: add it in the MCP servers section of the assistant editor.'}
        </p>
      </section>

      <section aria-label="Tools" className="rounded-lg border border-[#2d2d2d] bg-[#171717]">
        <header className="flex flex-wrap items-center gap-3 border-b border-[#2d2d2d] px-4 py-3">
          <h3 className="text-sm font-semibold text-white">{toolCount(server.tools.length)}</h3>
          <span className="flex-1 text-xs text-gray-500">Read on {new Date(server.tools_updated_at * 1000).toLocaleString()}. The models get this list until you accept another.</span>
          <button onClick={check} disabled={busy} className={smallButton}>
            <RefreshCw className={`w-3.5 h-3.5 ${busy ? 'animate-spin' : ''}`} />Check for changes
          </button>
        </header>
        {error && <p role="alert" className="border-b border-[#2d2d2d] px-4 py-3 text-xs text-red-400">{error}</p>}
        {changes && (noChanges(changes) ? (
          <p role="status" className="border-b border-[#2d2d2d] px-4 py-3 text-xs text-emerald-300">Nothing changed in the service.</p>
        ) : (
          <div className="space-y-3 border-b border-[#2d2d2d] p-4">
            <p className="text-xs text-gray-400">The service has another list. The models read the descriptions, so check that they only say what each tool does.</p>
            <ChangeList changes={changes} />
            <div className="flex justify-end gap-3">
              <button onClick={() => setChanges(null)} className="px-3 py-1.5 text-xs text-gray-400 hover:text-white">Not now</button>
              <button onClick={accept} disabled={busy} className={mainButton}>Accept changes</button>
            </div>
          </div>
        ))}
        <ul className="divide-y divide-[#2d2d2d]">
          {server.tools.map((t) => <li key={t.name} className="px-4 py-3"><ToolLine tool={t} /></li>)}
          {server.tools.length === 0 && <li className="px-4 py-3 text-xs text-gray-500">The service has no tools.</li>}
        </ul>
      </section>
    </div>
  );
};

/** The MCP servers: tools of other services that the assistants may call. */
const McpView: React.FC<{ onBack: () => void; onError: (message: string) => void }> = ({ onBack, onError }) => {
  const confirm = useConfirm();
  const [servers, setServers] = useState<McpServer[] | null>(null);
  const [failed, setFailed] = useState<string | null>(null);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [form, setForm] = useState<{ server: McpServer | null } | null>(null);

  const reload = useCallback(async () => {
    try {
      setServers(await apiService.listMcpServers());
      setFailed(null);
    } catch (err) {
      setFailed(messageOf(err, 'Failed to load the MCP servers.'));
    }
  }, []);
  useEffect(() => {
    reload();
  }, [reload]);

  const selected = servers?.find((s) => s.id === selectedId) ?? servers?.[0] ?? null;

  const remove = async (server: McpServer) => {
    if (server.assistants.length) {
      onError(`${server.name} is used by ${server.assistants.map((a) => a.name || a.id).join(', ')}. Remove it from them first.`);
      return;
    }
    if (!(await confirm.ask({ title: `Delete ${server.name}`, message: 'The server and its credential will be deleted. No assistant uses it.', confirmLabel: 'Delete' }))) return;
    try {
      await apiService.deleteMcpServer(server.id);
    } catch (err) {
      onError(messageOf(err, 'Failed to delete the server.'));
    }
    reload();
  };

  return (
    <div className="flex min-h-0 min-w-0 flex-1 flex-col text-gray-200">
      {confirm.dialog}
      <header className="flex h-14 shrink-0 items-center justify-between border-b border-[#2d2d2d] bg-[#111] px-6">
        <button onClick={onBack} className="inline-flex items-center gap-2 text-sm text-gray-400 hover:text-white"><ArrowLeft className="w-4 h-4" />Chat</button>
        <h1 className="flex items-center gap-2 text-sm font-semibold text-white"><Plug className="w-4 h-4 text-teal-300" />MCP</h1>
        <button onClick={() => setForm({ server: null })} className={mainButton}><Plus className="w-3.5 h-3.5" />Connect server</button>
      </header>
      {failed ? (
        <p role="alert" className="m-auto text-sm text-red-400">{failed}</p>
      ) : !servers ? (
        <p className="m-auto text-sm text-gray-500">Loading...</p>
      ) : servers.length === 0 ? (
        <div className="m-auto max-w-lg px-6 text-center">
          <Plug className="mx-auto w-8 h-8 text-teal-300" />
          <h2 className="mt-3 text-base font-semibold text-white">No MCP servers yet</h2>
          <p className="mt-2 text-sm text-gray-400">
            An MCP server gives tools of another service, such as a web search. Connect it here, then choose in each assistant which of its tools the model may use.
          </p>
          <button onClick={() => setForm({ server: null })} className={`${mainButton} mt-4`}><Plus className="w-3.5 h-3.5" />Connect server</button>
        </div>
      ) : (
        <div className="flex min-h-0 flex-1">
          <nav aria-label="MCP servers" className="w-72 shrink-0 overflow-y-auto border-r border-[#2d2d2d] bg-[#111] p-2">
            {servers.map((s) => (
              <button key={s.id} onClick={() => setSelectedId(s.id)} aria-current={s.id === selected?.id}
                      className={`w-full rounded-md px-3 py-2 text-left ${s.id === selected?.id ? 'bg-[#2d2d2d]' : 'hover:bg-[#1e1e1e]'}`}>
                <span className="block truncate text-sm text-gray-100">{s.name}</span>
                <span className="block truncate text-xs text-gray-500">
                  {toolCount(s.tools.length)} · {s.assistants.length ? s.assistants.map((a) => a.name || a.id).join(', ') : 'No assistant'}
                </span>
              </button>
            ))}
          </nav>
          <main className="min-w-0 flex-1 overflow-y-auto p-6">
            <div className="mx-auto max-w-4xl">
              {selected && (
                <ServerDetail key={selected.id} server={selected} onChanged={reload} onEdit={() => setForm({ server: selected })} onDelete={() => remove(selected)} />
              )}
            </div>
          </main>
        </div>
      )}
      {form && (
        <ServerForm server={form.server} onClose={() => setForm(null)} onSaved={(s) => {
          setForm(null);
          setSelectedId(s.id);
          reload();
        }} />
      )}
    </div>
  );
};

export default McpView;
