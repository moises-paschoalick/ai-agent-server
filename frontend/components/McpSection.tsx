import React, { useEffect, useState } from 'react';
import { AlertTriangle, Plus, Unlink } from 'lucide-react';
import { ApiError, apiService } from '../services/api';
import { MANY_MCP_TOOLS, addMcp, allowedCount, changeMcp, changesData, mcpItems, toggleTool } from '../services/mcp';
import type { McpServer, McpTool } from '../types';

export const ToolTag: React.FC<{ tool: McpTool }> = ({ tool }) => (!tool.available ? (
  <span className="rounded border border-[#3d3d3d] px-1.5 py-px text-[10px] text-gray-400">Not available</span>
) : tool.read_only ? null : (
  <span className="rounded border border-amber-500/40 bg-amber-500/10 px-1.5 py-px text-[10px] text-amber-300"
        title="The service does not say that this tool only reads">May change data</span>
));

const Warning: React.FC<{ children: React.ReactNode }> = ({ children }) => (
  <p role="note" className="flex items-start gap-2 rounded-md border border-amber-500/40 bg-amber-500/10 px-3 py-2 text-xs text-amber-300">
    <AlertTriangle size={14} className="mt-0.5 shrink-0" /><span>{children}</span>
  </p>
);

interface Props {
  /** The tools JSON of the editor: the mcp items live there. */
  tools: string;
  assistantId: string | null;
  label: React.ReactNode;
  onChange: (tools: string) => void;
}

/** The MCP servers of an assistant and the tools it may use, in its editor. Nothing is shown with MCP off. */
const McpSection: React.FC<Props> = ({ tools, assistantId, label, onChange }) => {
  const [servers, setServers] = useState<McpServer[] | null>(null);
  const [off, setOff] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [channels, setChannels] = useState<string[]>([]);

  useEffect(() => {
    let alive = true;
    apiService.listMcpServers().then((list) => alive && setServers(list), (err) => {
      if (!alive) return;
      if (err instanceof ApiError && err.status === 404) setOff(true);
      else setError(err instanceof Error && err.message ? err.message : 'Failed to load the MCP servers.');
    });
    if (assistantId) {
      apiService.listChannels().then((list) => alive && setChannels(list.filter((c) => c.assistant_id === assistantId).map((c) => c.name)), () => {});
    }
    return () => {
      alive = false;
    };
  }, [assistantId]);

  if (off) return null;
  const items = mcpItems(tools);
  const count = allowedCount(items ?? []);
  return (
    <div>
      {label}
      {error ? <p className="text-xs text-red-400">{error}</p>
        : !servers ? <p className="text-xs text-gray-500">Loading the MCP servers…</p>
        : !items ? <p className="text-xs text-gray-500">Fix the tools JSON to change the MCP servers.</p> : (
          <div className="space-y-2">
            <p className="text-[11px] text-gray-500">
              Tools of other services. Everyone who talks to this assistant uses them with the account of who connected the server.
            </p>
            {items.map((item, index) => {
              const server = servers.find((s) => s.id === item.server_id);
              const allowed = item.allowed_tools ?? [];
              const gone = allowed.filter((name) => !server?.tools.some((t) => t.name === name));
              const change = (patch: Parameters<typeof changeMcp>[2]) => onChange(changeMcp(tools, index, patch));
              return (
                <div key={index} className="rounded-md border border-[#2d2d2d] bg-[#1a1a1a] p-3">
                  <div className="flex items-center gap-2 text-xs">
                    <span className="min-w-0 truncate text-sm text-gray-200">{server?.name ?? item.server_id}</span>
                    <label className="ml-auto flex items-center gap-1.5 text-gray-500">
                      Label
                      <input className="w-36 rounded border border-[#2d2d2d] bg-[#212121] px-2 py-1 font-mono text-gray-200 outline-none focus:ring-1 focus:ring-emerald-500"
                             maxLength={24} value={item.server_label} title="The start of the names the model sees: lower case letters, digits and -"
                             onChange={(e) => change({ server_label: e.target.value })} />
                    </label>
                    <button type="button" onClick={() => change(null)} className="inline-flex items-center gap-1 text-gray-400 hover:text-red-400"
                            title="Remove from this assistant (the server stays)"><Unlink className="w-3 h-3" />Remove</button>
                  </div>
                  {!server && <p className="mt-2 text-xs text-red-400">This server no longer exists. Remove it to save.</p>}
                  <ul className="mt-2 space-y-1.5">
                    {server?.tools.map((t) => {
                      const on = allowed.includes(t.name);
                      return (
                        <li key={t.name}>
                          <label className={`flex items-start gap-2 text-xs ${t.available ? 'cursor-pointer' : 'opacity-60'}`}>
                            <input type="checkbox" className="mt-0.5 accent-emerald-500" checked={on} disabled={!t.available && !on}
                                   onChange={(e) => change({ allowed_tools: toggleTool(allowed, t.name, e.target.checked) })} />
                            <span className="min-w-0">
                              <span className="flex flex-wrap items-center gap-2"><span className="break-all font-mono text-gray-200">{t.name}</span><ToolTag tool={t} /></span>
                              <span className="block text-[11px] text-gray-500 line-clamp-2" title={t.description}>{t.available ? t.description : t.reason}</span>
                            </span>
                          </label>
                        </li>
                      );
                    })}
                    {server && gone.map((name) => (
                      <li key={name}>
                        <label className="flex cursor-pointer items-start gap-2 text-xs">
                          <input type="checkbox" className="mt-0.5 accent-emerald-500" checked onChange={() => change({ allowed_tools: toggleTool(allowed, name, false) })} />
                          <span><span className="font-mono text-gray-400">{name}</span><span className="block text-[11px] text-amber-300">The service no longer has it: the model does not get it.</span></span>
                        </label>
                      </li>
                    ))}
                  </ul>
                </div>
              );
            })}
            {servers.length === 0 ? <p className="text-xs text-gray-500">No servers yet. Connect one in MCP, on the top of the chat.</p> : (
              <div className="flex flex-wrap items-center gap-2">
                {servers.map((s) => (
                  <button key={s.id} type="button" onClick={() => onChange(addMcp(tools, s))}
                          className="inline-flex items-center gap-1 rounded border border-[#2d2d2d] px-2 py-1 text-xs text-emerald-400 hover:border-emerald-500/50 hover:text-emerald-300">
                    <Plus className="w-3 h-3" />{s.name}
                  </button>
                ))}
                {items.length > 0 && <span className="ml-auto text-[11px] text-gray-500">{count} MCP tool{count === 1 ? '' : 's'} allowed</span>}
              </div>
            )}
            {count > MANY_MCP_TOOLS && (
              <Warning>{count} tools allowed: all of them are sent in every call to the model, which costs more and makes it harder to choose the right one. Keep up to {MANY_MCP_TOOLS}.</Warning>
            )}
            {channels.length > 0 && changesData(items, servers) && (
              <Warning>This assistant answers on {channels.join(', ')}: anyone who writes there can trigger the tools marked <b>May change data</b>, with the account of who connected the server.</Warning>
            )}
          </div>
        )}
    </div>
  );
};

export default McpSection;
