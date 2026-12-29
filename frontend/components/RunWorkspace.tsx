import React, { useEffect, useMemo, useRef, useState } from 'react';
import { ArrowLeft, Bot, ChevronLeft, ChevronRight, Database, Download, FileUp, Menu, Plus, Settings2, Trash2, Workflow, X } from 'lucide-react';
import type { AssistantSummary, Channel, FlowConnection } from '../types';
import { apiService } from '../services/api';
import { channelBody, toChannelForm } from '../services/flow';
import { MissingConnection, flowState, importFlow } from '../services/flows';
import {
  DATABASES_TAB, FlowTab, SETTINGS_TAB, TabStatus, afterClosing, flowsWithoutTab, tabFlowId, withDeclaredFlows, freeName, namesOfOtherFlows } from '../services/runTabs';
import { AssistantFlows } from '../hooks/useAssistantFlows';
import { useContactThreads } from '../hooks/useContactThreads';
import ContactThreads from './ContactThreads';
import DatabasesView from './DatabasesView';
import { useConfirm } from './ConfirmDialog';
import FlowEditor from './flows/FlowEditor';
import ImportConnections from './flows/ImportConnections';
import { Field, button, input, primary, textOf } from './flows/ui';

interface RunWorkspaceProps {
  channel: Channel;
  assistants: AssistantSummary[];
  flows: AssistantFlows;
  onBack: () => void;
  onChannelSaved: (channel: Channel) => void;
  onOpenThread: (threadId: string) => void;
  onError: (message: string) => void;
  /** The flow whose tab is open first (from the playground's Edit). */
  initialFlowId?: string | null;
}

const STATE_STYLES = {
  published: 'text-emerald-300 bg-emerald-500/10 border-emerald-500/30',
  'draft changes': 'text-amber-300 bg-amber-500/10 border-amber-500/30',
  'not published': 'text-gray-400 bg-[#262626] border-[#3d3d3d]',
};

/**
 * A row that scrolls sideways without a scroll bar: an arrow at each end shows while there is more on that side,
 * and the active tab is brought into view.
 */
const ScrollRow: React.FC<{ children: React.ReactNode; activeKey: string }> = ({ children, activeKey }) => {
  const row = useRef<HTMLDivElement>(null);
  const [edges, setEdges] = useState({ left: false, right: false });

  const measure = () => {
    const el = row.current;
    if (!el) return;
    setEdges({ left: el.scrollLeft > 1, right: el.scrollLeft + el.clientWidth < el.scrollWidth - 1 });
  };

  useEffect(() => {
    const el = row.current;
    if (!el) return;
    measure();
    const observer = new ResizeObserver(measure);
    observer.observe(el);
    Array.from(el.children).forEach((child) => observer.observe(child as Element));
    return () => observer.disconnect();
  });

  useEffect(() => {
    row.current?.querySelector<HTMLElement>('[data-active="true"]')?.scrollIntoView({ block: 'nearest', inline: 'nearest' });
  }, [activeKey]);

  const scroll = (direction: 1 | -1) => row.current?.scrollBy({ left: direction * Math.max(160, (row.current.clientWidth ?? 0) * 0.6), behavior: 'smooth' });
  const arrow = 'shrink-0 grid place-items-center w-7 text-gray-400 hover:text-white hover:bg-[#1f1f1f] disabled:opacity-0 disabled:pointer-events-none transition';

  return (
    <div className="relative flex-1 min-w-0 flex items-stretch">
      <button type="button" className={`${arrow} border-r border-[#2d2d2d]`} onClick={() => scroll(-1)} disabled={!edges.left} aria-label="Scroll tabs left">
        <ChevronLeft className="w-4 h-4" />
      </button>
      <div ref={row} onScroll={measure}
           className="flex-1 min-w-0 flex items-stretch overflow-x-auto overflow-y-hidden [scrollbar-width:none] [&::-webkit-scrollbar]:hidden">
        {children}
      </div>
      <button type="button" className={`${arrow} border-l border-[#2d2d2d]`} onClick={() => scroll(1)} disabled={!edges.right} aria-label="Scroll tabs right">
        <ChevronRight className="w-4 h-4" />
      </button>
    </div>
  );
};

const tabClass = (active: boolean) =>
  `group relative h-full inline-flex items-center gap-1.5 px-3 text-sm border-b-2 transition whitespace-nowrap ${
    active ? 'text-white border-emerald-500 bg-[#0b0b0b]' : 'text-gray-400 border-transparent hover:text-white hover:bg-[#1a1a1a]'}`;

/**
 * The Run step of a channel as one workspace: the assistant and the threads, each flow of the assistant as a tab,
 * and the databases those flows query. Open tabs stay mounted, so switching never loses unsaved changes.
 */
const RunWorkspace: React.FC<RunWorkspaceProps> = ({ channel, assistants, flows, onBack, onChannelSaved, onOpenThread, onError, initialFlowId = null }) => {
  const [tabs, setTabs] = useState<FlowTab[]>(() => {
    const declared = withDeclaredFlows([], flows.mine, new Set(), {});
    return initialFlowId && !declared.some((t) => t.flowId === initialFlowId) ? [...declared, { key: initialFlowId, flowId: initialFlowId }] : declared;
  });
  const [active, setActive] = useState<string>(() =>
    initialFlowId ?? (flows.enabled && flows.mine[0] ? flows.mine[0].id : SETTINGS_TAB));
  /** Tabs shown at least once: mounted from then on, hidden when another is shown. */
  const [visited, setVisited] = useState<Set<string>>(() => new Set([active]));
  const [statuses, setStatuses] = useState<Record<string, TabStatus>>({});
  const [closed, setClosed] = useState<Set<string>>(new Set());
  const [focus, setFocus] = useState<{ connectionId: string; at: number; table?: { schema: string; table: string } | null } | null>(null);
  const [importing, setImporting] = useState(false);
  // An imported file waiting for its connections to be set up
  const [pending, setPending] = useState<{ fileName: string; data: unknown; missing: MissingConnection[]; connections: FlowConnection[]; error: string | null } | null>(null);
  const [importError, setImportError] = useState<string | null>(null);
  const [importNotice, setImportNotice] = useState<string | null>(null);
  const file = useRef<HTMLInputElement>(null);
  // The export of each open flow tab, for the menu
  const exporters = useRef<Record<string, () => void>>({});
  const [menuOpen, setMenuOpen] = useState(false);
  const menu = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (!menuOpen) return;
    const close = (e: MouseEvent) => { if (!menu.current?.contains(e.target as Node)) setMenuOpen(false); };
    const esc = (e: KeyboardEvent) => { if (e.key === 'Escape') setMenuOpen(false); };
    document.addEventListener('mousedown', close);
    document.addEventListener('keydown', esc);
    return () => { document.removeEventListener('mousedown', close); document.removeEventListener('keydown', esc); };
  }, [menuOpen]);
  const newCount = useRef(0);

  const assistant = assistants.find((a) => a.id === channel.assistant_id) ?? null;
  const assistantName = assistant ? assistant.name ?? '(unnamed)' : null;

  // Flows declared later (published from a tab, or by the API) get a tab too
  useEffect(() => {
    setTabs((prev) => withDeclaredFlows(prev, flows.mine, closed, statuses));
  }, [flows.mine]);

  const show = (key: string) => {
    setActive(key);
    setVisited((set) => (set.has(key) ? set : new Set(set).add(key)));
  };

  const confirm = useConfirm();
  const dirtyTabs = tabs.filter((t) => statuses[t.key]?.dirty);
  const others = useMemo(() => flowsWithoutTab(flows.all, tabs, statuses), [flows.all, tabs, statuses]);
  const flowById = (id: string | null) => (id ? flows.all.find((f) => f.id === id) ?? null : null);

  const names = (list: string[]) => list.map((n, i) => <React.Fragment key={i}>{i > 0 && ', '}<strong className="text-gray-200">{n}</strong></React.Fragment>);
  const back = async () => {
    if (dirtyTabs.length && !(await confirm.ask({
      title: 'Leave without saving?',
      message: <>{names(dirtyTabs.map((t) => statuses[t.key].name))} {dirtyTabs.length === 1 ? 'has' : 'have'} changes not saved. They are lost if you leave.</>,
      confirmLabel: 'Discard and leave', cancelLabel: 'Keep editing',
    }))) return;
    onBack();
  };

  const openFlow = (flowId: string | null) => {
    const existing = flowId && tabs.find((t) => tabFlowId(t, statuses) === flowId);
    if (existing) {
      show(existing.key);
      return;
    }
    const key = flowId ?? `new-${++newCount.current}`;
    setTabs((prev) => [...prev, { key, flowId }]);
    if (flowId) setClosed((set) => { const next = new Set(set); next.delete(flowId); return next; });
    show(key);
  };

  const closeTab = async (tab: FlowTab) => {
    const status = statuses[tab.key];
    if (status?.dirty && !(await confirm.ask({
      title: 'Close without saving?',
      message: <>{names([status.name])} has changes not saved. They are lost if you close the tab.</>,
      confirmLabel: 'Discard and close', cancelLabel: 'Keep editing',
    }))) return;
    const id = tabFlowId(tab, statuses);
    if (id) setClosed((set) => new Set(set).add(id));
    if (active === tab.key) show(afterClosing(tabs, tab.key));
    setTabs((prev) => prev.filter((t) => t.key !== tab.key));
    setVisited((set) => { const next = new Set(set); next.delete(tab.key); return next; });
    setStatuses(({ [tab.key]: _, ...rest }) => rest);
  };

  /** Deletes the flow of the tab on the server (an unsaved tab is only closed); its tool leaves the assistants. */
  const deleteFlow = async (tab: FlowTab) => {
    const id = tabFlowId(tab, statuses);
    const view = flowById(id);
    const name = statuses[tab.key]?.name ?? view?.trigger.name ?? 'New flow';
    const published = view?.status === 'published';
    if (!(await confirm.ask({
      title: 'Delete the flow?',
      message: <>{names([name])} is deleted.{published ? ' It is published: the assistants stop calling its tool.' : ''} This cannot be undone.</>,
      confirmLabel: 'Delete flow',
    }))) return;
    if (id) {
      try {
        await apiService.deleteFlow(id);
      } catch (e) {
        onError(e instanceof Error ? e.message : String(e));
        return;
      }
    }
    setStatuses((s) => ({ ...s, [tab.key]: { ...s[tab.key], dirty: false } }));
    if (id) setClosed((set) => new Set(set).add(id));
    if (active === tab.key) show(afterClosing(tabs, tab.key));
    setTabs((prev) => prev.filter((t) => t.key !== tab.key));
    setVisited((set) => { const next = new Set(set); next.delete(tab.key); return next; });
    setStatuses(({ [tab.key]: _, ...rest }) => rest);
    flows.reload();
  };

  /** Creates the draft of the file and opens it; the nodes use the connections chosen in the setup step. */
  const createImported = async (data: unknown, connections: FlowConnection[], chosen: Record<string, string>) => {
    const { draft, missing } = importFlow(data, connections, chosen);
    if (missing.length) throw new Error(`No connection set for ${missing.map((m) => m.name).join(', ')}.`);
    // Two flows cannot share a tool name: a file named like a flow here comes in as <name>_2
    const name = freeName(draft.trigger.name, namesOfOtherFlows(await apiService.listFlows(), null));
    if (name !== draft.trigger.name) {
      setImportNotice(`A flow named ${draft.trigger.name} already exists, so the imported one is ${name}. Rename it in its Tool (input) if you like.`);
      draft.trigger = { ...draft.trigger, name };
    }
    const created = await apiService.createFlow(draft);
    flows.reload();
    openFlow(created.id);
  };

  /** A .flow.json becomes a new draft, opened in a tab; connections it names that do not exist are set up first. */
  const importFile = async (chosen: File | undefined) => {
    if (!chosen) return;
    setImportError(null);
    setImporting(true);
    try {
      let data: unknown;
      try {
        data = JSON.parse(await chosen.text());
      } catch {
        throw new Error(`${chosen.name} is not valid JSON.`);
      }
      const connections = await apiService.listFlowConnections();
      const { missing } = importFlow(data, connections);
      if (missing.length) {
        setPending({ fileName: chosen.name, data, missing, connections, error: null });
        return;
      }
      await createImported(data, connections, {});
    } catch (err) {
      setImportError(textOf(err, 'Failed to import the flow.'));
    } finally {
      setImporting(false);
      if (file.current) file.current.value = '';
    }
  };

  const finishImport = async (chosen: Record<string, string>) => {
    if (!pending) return;
    setImporting(true);
    try {
      await createImported(pending.data, pending.connections, chosen);
      setPending(null);
    } catch (err) {
      setPending((p) => (p ? { ...p, error: textOf(err, 'Failed to import the flow.') } : p));
    } finally {
      setImporting(false);
    }
  };

  const viewTables = (connectionId: string, table?: { schema: string; table: string } | null) => {
    setFocus({ connectionId, at: Date.now(), table });
    show(DATABASES_TAB);
  };

  const isShown = (key: string) => active === key;
  const mounted = (key: string) => visited.has(key);

  return (
    <div className="flex-1 min-w-0 flex flex-col text-gray-200 bg-[#0b0b0b]">
      {confirm.dialog}
      <header className="h-14 shrink-0 flex items-center gap-3 px-4 border-b border-[#2d2d2d] bg-[#111]">
        <button onClick={() => void back()} className="inline-flex items-center gap-2 text-sm text-gray-400 hover:text-white">
          <ArrowLeft className="w-4 h-4" /><span className="max-w-[12rem] truncate">{channel.name}</span>
        </button>
        <span className="h-6 w-px bg-[#2d2d2d]" />
        <span className="grid place-items-center w-8 h-8 rounded-lg bg-emerald-500/20"><Bot className="w-4 h-4 text-emerald-300" /></span>
        <div className="min-w-0">
          <h1 className="text-sm font-semibold text-white">2. Run</h1>
          <button onClick={() => show(SETTINGS_TAB)} className="block text-xs text-emerald-300/90 hover:text-emerald-200 truncate max-w-md" title="Change the assistant">
            {assistant ? `${assistantName} · ${assistant.model}` : `Assistant not found: ${channel.assistant_id}`}
          </button>
        </div>
        <span className="ml-auto text-xs text-gray-500 hidden lg:block">
          {dirtyTabs.length ? `${dirtyTabs.length} not saved · kept while you switch tabs` : 'Each tab keeps its changes while you switch'}
        </span>
        {flows.enabled && (() => {
          const activeTab = tabs.find((t) => t.key === active);
          const activeName = activeTab ? statuses[activeTab.key]?.name ?? flowById(tabFlowId(activeTab, statuses))?.trigger.name ?? 'New flow' : null;
          const item = 'w-full flex items-start gap-2.5 px-3 py-2 text-left text-sm hover:bg-[#262626] disabled:opacity-40 disabled:hover:bg-transparent';
          return (
            <div ref={menu} className="relative ml-2 lg:ml-0">
              <button onClick={() => setMenuOpen(!menuOpen)} aria-haspopup="menu" aria-expanded={menuOpen} aria-label="Flow menu"
                      className="grid place-items-center w-9 h-9 rounded-md border border-[#2d2d2d] text-gray-300 hover:text-white hover:bg-[#1f1f1f]">
                <Menu className="w-4 h-4" />
              </button>
              {menuOpen && (
                <div role="menu" className="absolute right-0 top-11 z-30 w-72 py-1 rounded-lg border border-[#2d2d2d] bg-[#171717] shadow-xl shadow-black/50">
                  <button role="menuitem" className={item} disabled={!activeTab}
                          onClick={() => { if (activeTab) exporters.current[activeTab.key]?.(); setMenuOpen(false); }}>
                    <Download className="w-4 h-4 mt-0.5 text-gray-400" />
                    <span>
                      <span className="block text-gray-100">Export{activeName ? <span className="font-mono"> {activeName}</span> : ''}</span>
                      <span className="block text-[11px] text-gray-500">{activeTab ? 'The flow of this tab as .flow.json, saved or not. No secrets.' : 'Open a flow tab to export it.'}</span>
                    </span>
                  </button>
                  <button role="menuitem" className={item} disabled={importing} onClick={() => { setMenuOpen(false); file.current?.click(); }}>
                    <FileUp className="w-4 h-4 mt-0.5 text-gray-400" />
                    <span>
                      <span className="block text-gray-100">Import flow…</span>
                      <span className="block text-[11px] text-gray-500">A .flow.json, or a body of POST /flows: opens in a new tab.</span>
                    </span>
                  </button>
                  <div className="my-1 border-t border-[#2d2d2d]" />
                  <button role="menuitem" className={item} disabled={!activeTab}
                          onClick={() => { setMenuOpen(false); if (activeTab) void deleteFlow(activeTab); }}>
                    <Trash2 className="w-4 h-4 mt-0.5 text-red-400" />
                    <span>
                      <span className="block text-red-300">Delete{activeName ? <span className="font-mono"> {activeName}</span> : ''}</span>
                      <span className="block text-[11px] text-gray-500">{activeTab ? 'Removes the flow and its tool from the assistants.' : 'Open a flow tab to delete it.'}</span>
                    </span>
                  </button>
                </div>
              )}
            </div>
          );
        })()}
      </header>

      <nav aria-label="Run tabs" className="h-10 shrink-0 flex items-stretch border-b border-[#2d2d2d] bg-[#111]">
        <button role="tab" aria-selected={isShown(SETTINGS_TAB)} onClick={() => show(SETTINGS_TAB)} className={`${tabClass(isShown(SETTINGS_TAB))} shrink-0 border-r border-r-[#2d2d2d]`}>
          <Settings2 className="w-4 h-4" />Assistant & threads
        </button>
        {flows.enabled && (
          <>
            <ScrollRow activeKey={active}>
            {tabs.map((tab) => {
              const status = statuses[tab.key];
              const view = flowById(tabFlowId(tab, statuses));
              const name = status?.name ?? view?.tool_name ?? view?.trigger.name ?? 'New flow';
              return (
                <div key={tab.key} data-active={isShown(tab.key)} className={`${tabClass(isShown(tab.key))} shrink-0`}>
                  <button role="tab" aria-selected={isShown(tab.key)} onClick={() => show(tab.key)} className="inline-flex items-center gap-1.5 font-mono"
                          title={view ? `${name} · ${flowState(view)}` : name}>
                    <Workflow className="w-3.5 h-3.5 text-emerald-400" />
                    <span className="max-w-[10rem] truncate">{name}</span>
                    {status?.dirty && <span className="w-1.5 h-1.5 rounded-full bg-amber-400" aria-label="not saved" />}
                    {!status?.dirty && view && flowState(view) !== 'published' && <span className="w-1.5 h-1.5 rounded-full bg-gray-500" aria-label={flowState(view)} />}
                  </button>
                  <button onClick={() => void closeTab(tab)} aria-label={`Close ${name}`}
                          className="p-0.5 rounded text-gray-600 opacity-0 group-hover:opacity-100 focus:opacity-100 hover:text-white hover:bg-[#2d2d2d]">
                    <X className="w-3 h-3" />
                  </button>
                </div>
              );
            })}
            <button onClick={() => openFlow(null)} className="shrink-0 inline-flex items-center gap-1 px-3 text-sm text-gray-400 hover:text-emerald-300 whitespace-nowrap" title="New flow">
              <Plus className="w-4 h-4" />New flow
            </button>
            <input ref={file} type="file" accept=".json,application/json" className="hidden" aria-label="Flow file" onChange={(e) => importFile(e.target.files?.[0])} />
            {others.length > 0 && (
              <select aria-label="Open another flow" value="" onChange={(e) => e.target.value && openFlow(e.target.value)}
                      className="shrink-0 my-1.5 ml-1 mr-2 max-w-[11rem] bg-transparent border border-[#2d2d2d] rounded-md px-2 text-xs text-gray-400">
                <option value="">Open another flow…</option>
                {others.map((f) => <option key={f.id} value={f.id}>{f.tool_name ?? f.trigger.name} · {flowState(f)}</option>)}
              </select>
            )}
            </ScrollRow>
            <button role="tab" aria-selected={isShown(DATABASES_TAB)} onClick={() => show(DATABASES_TAB)} className={`${tabClass(isShown(DATABASES_TAB))} shrink-0 border-l border-l-[#2d2d2d]`}>
              <Database className="w-4 h-4 text-violet-300" />Databases
            </button>
          </>
        )}
      </nav>
      {pending && (
        <ImportConnections
          fileName={pending.fileName}
          missing={pending.missing}
          connections={pending.connections}
          busy={importing}
          error={pending.error}
          onImport={finishImport}
          onCreated={(c) => setPending((p) => (p ? { ...p, connections: [...p.connections, c] } : p))}
          onCancel={() => setPending(null)}
        />
      )}
      {importNotice && (
        <div role="status" className="flex items-start gap-2 px-4 py-2 text-sm text-amber-200 bg-amber-500/5 border-b border-[#2d2d2d]">
          <span className="flex-1">{importNotice}</span>
          <button onClick={() => setImportNotice(null)} aria-label="Close message" className="text-gray-500 hover:text-white"><X className="w-4 h-4" /></button>
        </div>
      )}
      {importError && (
        <div role="alert" className="flex items-start gap-2 px-4 py-2 text-sm text-red-300 bg-red-500/5 border-b border-[#2d2d2d]">
          <span className="flex-1">{importError}</span>
          <button onClick={() => setImportError(null)} aria-label="Close message" className="text-gray-500 hover:text-white"><X className="w-4 h-4" /></button>
        </div>
      )}

      <div className="flex-1 min-h-0 flex flex-col">
        <div className={isShown(SETTINGS_TAB) ? 'flex-1 min-h-0 overflow-y-auto' : 'hidden'}>
          <RunSettings
            channel={channel}
            assistants={assistants}
            flows={flows}
            dirtyFlows={dirtyTabs.map((t) => statuses[t.key].name)}
            onOpenFlow={openFlow}
            onSaved={onChannelSaved}
            onOpenThread={onOpenThread}
          />
        </div>
        {flows.enabled && tabs.filter((t) => mounted(t.key)).map((tab) => (
          <div key={tab.key} className={isShown(tab.key) ? 'flex-1 min-h-0 flex' : 'hidden'}>
            <FlowEditor
              flowId={tab.flowId}
              channel={channel}
              assistantName={assistantName}
              active={isShown(tab.key)}
              onChanged={flows.reload}
              onOpenThread={onOpenThread}
              onViewTables={viewTables}
              onStatus={(status) => setStatuses((prev) => ({ ...prev, [tab.key]: status }))}
              registerExport={(fn) => { exporters.current[tab.key] = fn; }}
              takenNames={namesOfOtherFlows(flows.all, tabFlowId(tab, statuses))}
            />
          </div>
        ))}
        {flows.enabled && mounted(DATABASES_TAB) && (
          <div className={isShown(DATABASES_TAB) ? 'flex-1 min-h-0 flex' : 'hidden'}>
            <DatabasesView focus={focus} onError={onError} />
          </div>
        )}
      </div>
    </div>
  );
};

// ---------------------------------------------------------------- settings tab

const RunSettings: React.FC<{
  channel: Channel;
  assistants: AssistantSummary[];
  flows: AssistantFlows;
  dirtyFlows: string[];
  onOpenFlow: (flowId: string | null) => void;
  onSaved: (channel: Channel) => void;
  onOpenThread: (threadId: string) => void;
}> = ({ channel, assistants, flows, dirtyFlows, onOpenFlow, onSaved, onOpenThread }) => {
  const [assistantId, setAssistantId] = useState(channel.assistant_id);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const contactThreads = useContactThreads(channel.id);
  const confirm = useConfirm();
  const changesAssistant = assistantId !== channel.assistant_id;
  const threadChanges = Object.keys(contactThreads.choices).length > 0;

  useEffect(() => setAssistantId(channel.assistant_id), [channel.assistant_id]);

  const save = async () => {
    if (changesAssistant && dirtyFlows.length && !(await confirm.ask({
      title: 'Change the assistant?',
      message: <>The flows open in tabs belong to the current assistant, and {dirtyFlows.join(', ')} {dirtyFlows.length === 1 ? 'has' : 'have'} changes not saved that are lost.</>,
      confirmLabel: 'Change assistant', cancelLabel: 'Keep editing',
    }))) return;
    setSaving(true);
    setError(null);
    setNotice(null);
    try {
      if (changesAssistant) {
        onSaved(await apiService.updateChannel(channel.id, channelBody({ ...toChannelForm(channel, null), assistantId })));
      } else {
        await contactThreads.save();
      }
      setNotice('Saved.');
    } catch (err) {
      setError(textOf(err, 'Failed to save.'));
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="max-w-3xl mx-auto p-6 space-y-6">
      {confirm.dialog}
      <section className="p-4 rounded-xl border border-[#2d2d2d] bg-[#111] space-y-3">
        <Field label="Assistant" hint="Model, instructions and tools are edited in the assistant. Changing it starts a new conversation with each contact; the old ones are kept.">
          <select className={input} value={assistantId} onChange={(e) => setAssistantId(e.target.value)}>
            {!assistants.some((a) => a.id === assistantId) && <option value={assistantId}>Not found: {assistantId}</option>}
            {assistants.map((a) => <option key={a.id} value={a.id}>{a.name ?? '(unnamed)'} · {a.model}</option>)}
          </select>
        </Field>
      </section>

      {flows.enabled && (
        <section className="p-4 rounded-xl border border-[#2d2d2d] bg-[#111]">
          <h3 className="text-[11px] font-semibold text-gray-400 uppercase tracking-wider mb-1">Flows</h3>
          <p className="text-xs text-gray-500 mb-3">
            The logic of the run: tools the server runs when the model calls them, calling a REST API or querying Postgres. They count for every use of the assistant.
          </p>
          {flows.error && <p role="alert" className="text-xs text-red-400 mb-2">{flows.error}</p>}
          {flows.mine.length === 0 ? (
            <div className="py-6 text-center">
              <Workflow className="w-8 h-8 mx-auto mb-2 text-emerald-400/60" />
              <p className="text-sm text-gray-400 mb-3">The assistant has no flow yet.</p>
              <button className={primary} onClick={() => onOpenFlow(null)} disabled={changesAssistant}><Plus className="w-4 h-4" />Create the first flow</button>
            </div>
          ) : (
            <ul className="grid sm:grid-cols-2 gap-2">
              {flows.mine.map((f) => {
                const state = flowState(f);
                return (
                  <li key={f.id}>
                    <button onClick={() => onOpenFlow(f.id)} disabled={changesAssistant}
                            className="w-full flex items-center gap-2.5 px-3 py-2 rounded-md bg-[#1a1a1a] border border-[#2d2d2d] text-left hover:border-emerald-500/50 disabled:opacity-50">
                      <Workflow className="w-4 h-4 text-emerald-400 shrink-0" />
                      <span className="flex-1 min-w-0 text-sm font-mono text-gray-200 truncate">{f.tool_name ?? f.trigger.name}</span>
                      <span className={`px-1.5 py-0.5 text-[11px] rounded border ${STATE_STYLES[state]}`}>{state}</span>
                    </button>
                  </li>
                );
              })}
            </ul>
          )}
        </section>
      )}

      <section className="p-4 rounded-xl border border-[#2d2d2d] bg-[#111]">
        <ContactThreads channelId={channel.id} state={contactThreads} assistants={assistants} disabled={changesAssistant} onOpenThread={onOpenThread} />
      </section>

      <div className="flex items-center gap-3">
        <button className={primary} onClick={save} disabled={saving || (!changesAssistant && !threadChanges)}>{saving ? 'Saving…' : 'Save'}</button>
        {changesAssistant && <button className={button} onClick={() => setAssistantId(channel.assistant_id)}>Undo</button>}
        {error && <p role="alert" className="text-sm text-red-400">{error}</p>}
        {notice && !error && <p role="status" className="text-sm text-emerald-300">{notice}</p>}
      </div>
    </div>
  );
};

export default RunWorkspace;
