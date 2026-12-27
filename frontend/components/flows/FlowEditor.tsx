import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  Background, Connection, Controls, Edge, ReactFlow, ReactFlowProvider, addEdge, useEdgesState, useNodesState, useReactFlow,
} from '@xyflow/react';
import { Database, FlaskConical, Globe, ListTree, LogOut, PencilLine, Upload, X } from 'lucide-react';
import { ApiError, apiService } from '../../services/api';
import type { Channel, FlowConnection, FlowExecution, FlowNodeType, FlowTrigger, FlowView } from '../../types';
import {
  EditorNode, ERROR_PORT, FlowNode, NODE_TYPES, exportFileName, exportFlow, TRIGGER_ID, TriggerNode, canConnect, citedNode, declaredNames, defaultConfig, flowState,
  newDraft, newNodeId, stepStates, toCanvas, toDraft, toEdge, travelledEdges, withFunction, withoutRule,
} from '../../services/flows';
import { CanvasOverlay, OverlayContext, nodeTypes } from './FlowNodes';
import NodePanel from './NodePanel';
import TestDialog from './TestDialog';
import ExecutionList from './ExecutionList';
import DebugPanel from './DebugPanel';
import { button, primary, textOf } from './ui';

const PUBLISH_NOTE_KEY = 'agent.flows.publishNote';

/** Publish with changes the runs do not use yet. */
const publishPending = 'inline-flex items-center gap-1.5 px-3 py-1.5 text-sm font-semibold rounded-md border border-red-400 bg-red-600 text-white shadow-[0_0_0_3px_rgba(239,68,68,0.25)] hover:bg-red-500 transition disabled:opacity-50';

const PALETTE_ICONS: Record<FlowNodeType, React.FC<{ className?: string }>> = {
  'http-request': Globe,
  postgres: Database,
  switch: ListTree,
  set: PencilLine,
  'tool-output': LogOut,
};

const DRAG_TYPE = 'application/x-flow-node';

/** The nodes with debug on are kept in this browser, per flow; they are not part of the flow. */
const debugKey = (flowId: string) => `flow-debug:${flowId}`;

function readDebug(flowId: string | null): Set<string> {
  if (!flowId) return new Set();
  try {
    return new Set(JSON.parse(localStorage.getItem(debugKey(flowId)) ?? '[]'));
  } catch {
    return new Set();
  }
}

function writeDebug(flowId: string, ids: Set<string>) {
  try {
    if (ids.size) localStorage.setItem(debugKey(flowId), JSON.stringify([...ids]));
    else localStorage.removeItem(debugKey(flowId));
  } catch {
    // only a convenience
  }
}

interface FlowEditorProps {
  /** null creates a flow. */
  flowId: string | null;
  channel: Channel;
  assistantName: string | null;
  /** A flow was saved, published or taken from the assistant: the channel reads its flows again. */
  onChanged: () => void;
  onOpenThread?: (threadId: string) => void;
  /** View tables in a Postgres node: the Databases tab of the run workspace, on that connection. */
  onViewTables?: (connectionId: string, table?: { schema: string; table: string } | null) => void;
  /** The tab of this flow is the one shown: the connections are read again (one may have been made in Databases). */
  active?: boolean;
  /** The name, the id once saved and whether there are unsaved changes, for the tab and the exit check. */
  onStatus?: (status: { name: string; flowId: string | null; dirty: boolean }) => void;
  /** Tool names of the other flows: a flow cannot take one (assistants find flows by name). */
  takenNames?: string[];
  /** Gives the run workspace the export of this tab, for its menu. */
  registerExport?: (exportFile: () => void) => void;
}

interface Shown {
  execution: FlowExecution;
  /** A test just run, or an execution chosen in the list. */
  source: 'test' | 'list';
}

const Editor: React.FC<FlowEditorProps> = ({ flowId, channel, assistantName, onChanged, onOpenThread, onViewTables, active = true, onStatus, registerExport, takenNames = [] }) => {
  const [flow, setFlow] = useState<FlowView | null>(null);
  const [loading, setLoading] = useState(flowId !== null);
  const [nodes, setNodes, onNodesChange] = useNodesState<EditorNode>([]);
  const [edges, setEdges, onEdgesChange] = useEdgesState<Edge>([]);
  const [saved, setSaved] = useState<string>('');
  const [selectedId, setSelectedId] = useState<string | null>(TRIGGER_ID);
  const [connections, setConnections] = useState<FlowConnection[]>([]);
  const [shown, setShown] = useState<Shown | null>(null);
  const [invalidId, setInvalidId] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState<string | null>(null);
  const [tab, setTab] = useState<'node' | 'debug' | 'executions'>('node');
  const [debugIds, setDebugIds] = useState<Set<string>>(() => readDebug(flowId));
  const [testing, setTesting] = useState(false);
  const [executionsKey, setExecutionsKey] = useState(0);
  const [declared, setDeclared] = useState<string[] | null>(null);
  const { screenToFlowPosition } = useReactFlow();
  const pane = useRef<HTMLDivElement>(null);

  const draftJson = useMemo(() => (nodes.length ? JSON.stringify(toDraft(flow?.name ?? null, nodes, edges)) : ''), [nodes, edges, flow?.name]);
  const dirty = draftJson !== saved;

  const load = (view: FlowView | null, draft = view ?? newDraft(`tool_${Date.now().toString(36)}`)) => {
    const canvas = toCanvas(draft);
    setNodes(canvas.nodes);
    setEdges(canvas.edges);
    setSaved(view ? JSON.stringify(toDraft(view.name, canvas.nodes, canvas.edges)) : '');
  };

  const readDeclared = useCallback(async () => {
    try {
      setDeclared(declaredNames((await apiService.getAssistant(channel.assistant_id))?.tools));
    } catch {
      setDeclared(null);
    }
  }, [channel.assistant_id]);

  useEffect(() => {
    let alive = true;
    (async () => {
      try {
        const [view, conns] = await Promise.all([flowId ? apiService.getFlow(flowId) : Promise.resolve(null), apiService.listFlowConnections()]);
        if (!alive) return;
        setFlow(view);
        setConnections(conns);
        load(view);
      } catch (err) {
        if (alive) setError(textOf(err, 'Failed to load the flow.'));
      } finally {
        if (alive) setLoading(false);
      }
    })();
    readDeclared();
    return () => {
      alive = false;
    };
  }, [flowId]);

  useEffect(() => {
    if (flow) writeDebug(flow.id, debugIds);
  }, [flow?.id, debugIds]);

  const toggleDebug = useCallback((id: string) => setDebugIds((prev) => {
    const next = new Set(prev);
    if (next.has(id)) next.delete(id);
    else next.add(id);
    return next;
  }), []);

  // Closing the tab with unsaved changes asks first
  useEffect(() => {
    if (!dirty) return;
    const warn = (e: BeforeUnloadEvent) => e.preventDefault();
    window.addEventListener('beforeunload', warn);
    return () => window.removeEventListener('beforeunload', warn);
  }, [dirty]);

  // The other tabs stay mounted, so nothing is lost when switching: the workspace asks only when it closes
  const viewTables = onViewTables;

  const firstActive = useRef(true);
  useEffect(() => {
    if (firstActive.current) {
      firstActive.current = false;
      return;
    }
    if (!active) return;
    apiService.listFlowConnections().then(setConnections).catch(() => {});
  }, [active]);

  // --- Editing ---

  const updateNode = (id: string, change: (n: EditorNode) => EditorNode) => setNodes((list) => list.map((n) => (n.id === id ? change(n) : n)));

  const setTrigger = (trigger: FlowTrigger) => updateNode(TRIGGER_ID, (n) => ({ ...n, data: { ...n.data, trigger } }) as TriggerNode);

  const setConfig = (id: string, config: Record<string, any>) => updateNode(id, (n) => ({ ...n, data: { ...n.data, config } }) as FlowNode);

  const setErrorPort = (id: string, on: boolean) => {
    updateNode(id, (n) => ({ ...n, data: { ...n.data, errorPort: on } }) as FlowNode);
    if (!on) setEdges((list) => list.filter((e) => !(e.source === id && e.sourceHandle === ERROR_PORT)));
  };

  const removeRule = (id: string, index: number) => {
    const node = nodes.find((n): n is FlowNode => n.id === id && n.type === 'flow');
    if (!node) return;
    setConfig(id, { ...node.data.config, rules: (node.data.config.rules ?? []).filter((_: unknown, i: number) => i !== index) });
    setEdges((list) => withoutRule(list, id, index));
  };

  const deleteNode = (id: string) => {
    if (id === TRIGGER_ID) return;
    setNodes((list) => list.filter((n) => n.id !== id));
    setEdges((list) => list.filter((e) => e.source !== id && e.target !== id));
    setSelectedId(null);
  };

  const addNode = (type: FlowNodeType, position: { x: number; y: number }) => {
    const id = newNodeId(type, nodes);
    const node: FlowNode = { id, type: 'flow', position, data: { nodeType: type, config: defaultConfig(type), errorPort: false } };
    setNodes((list) => [...list.map((n) => ({ ...n, selected: false })), { ...node, selected: true }]);
    setSelectedId(id);
    setTab('node');
  };

  const addAtCenter = (type: FlowNodeType) => {
    const rect = pane.current?.getBoundingClientRect();
    if (!rect) return;
    const p = screenToFlowPosition({ x: rect.left + rect.width / 2, y: rect.top + rect.height / 2 });
    // Each new node a step down and right of the last, so a few clicks do not stack them
    const step = (nodes.length % 5) * 60;
    addNode(type, { x: p.x - 112 + step, y: p.y - 40 + step });
  };

  const onDrop = (e: React.DragEvent) => {
    e.preventDefault();
    const type = e.dataTransfer.getData(DRAG_TYPE) as FlowNodeType;
    if (!NODE_TYPES.some((t) => t.type === type)) return;
    const p = screenToFlowPosition({ x: e.clientX, y: e.clientY });
    addNode(type, { x: p.x - 112, y: p.y - 30 });
  };

  const onConnect = (c: Connection) => {
    if (!canConnect(c)) return;
    const edge = toEdge({ source: c.source, source_port: c.sourceHandle ?? '0', target: c.target });
    setEdges((list) => (list.some((e) => e.id === edge.id) ? list : addEdge(edge, list)));
  };

  // --- Saving, testing, publishing ---

  const fail = (err: unknown, fallback: string) => {
    const message = textOf(err, fallback);
    setError(message);
    const cited = err instanceof ApiError ? citedNode(message) : null;
    setInvalidId(cited);
    if (cited && nodes.some((n) => n.id === cited)) {
      setSelectedId(cited);
      setTab('node');
    }
  };

  /**
   * Declares the flow's tool in the assistant of the channel, by name, when not declared yet; the server keeps the
   * definition equal to the flow's. True when it was added now.
   */
  const declare = async (name: string): Promise<boolean> => {
    try {
      const assistant = await apiService.getAssistant(channel.assistant_id);
      const tools = withFunction(assistant?.tools ?? [], name);
      if (tools) await apiService.updateAssistant(channel.assistant_id, { tools });
      await readDeclared();
      return !!tools;
    } catch (err) {
      setError(`Saved, but the assistant was not changed: ${textOf(err, 'failed to declare the tool')}. Add the function ${name} to its tools.`);
      return false;
    }
  };

  /** Writes the draft (creating the flow the first time, and declaring it); null when the backend refused it. */
  const save = async (): Promise<FlowView | null> => {
    setError(null);
    setNotice(null);
    setInvalidId(null);
    try {
      const draft = toDraft(flow?.name ?? null, nodes, edges);
      const created = !flow;
      const view = flow ? await apiService.updateFlow(flow.id, draft) : await apiService.createFlow(draft);
      setFlow(view);
      setSaved(JSON.stringify(draft));
      if (created && (await declare(view.trigger.name))) {
        setNotice(`Saved, and ${assistantName ?? 'the assistant'} now declares ${view.trigger.name}. It is used after you publish.`);
      }
      onChanged();
      return view;
    } catch (err) {
      fail(err, 'Failed to save the flow.');
      return null;
    }
  };

  const run = async (label: string, action: () => Promise<void>) => {
    setBusy(label);
    try {
      await action();
    } finally {
      setBusy(null);
    }
  };


  const runTest = (args: Record<string, any>) => run('test', async () => {
    const view = await save();
    if (!view) {
      setTesting(false);
      return;
    }
    try {
      const execution = await apiService.testFlow(view.id, args);
      setFlow((f) => (f ? { ...f, last_test_arguments: args } : f));
      setShown({ execution, source: 'test' });
      setTab('debug');
      setExecutionsKey((k) => k + 1);
      setTesting(false);
    } catch (err) {
      setTesting(false);
      fail(err, 'Failed to test the flow.');
    }
  });

  const triggerOf = () => (nodes.find((n): n is TriggerNode => n.type === 'trigger')?.data.trigger ?? null);

  const publish = () => run('publish', async () => {
    const view = await save();
    if (!view) return;
    let published: FlowView;
    try {
      published = await apiService.publishFlow(view.id);
    } catch (err) {
      fail(err, 'Failed to publish the flow.');
      return;
    }
    setFlow(published);
    // The server already updated the declarations; a flow opened from the list may not be declared here yet
    const added = await declare(published.tool_name ?? published.trigger.name);
    onChanged();
    setNotice(`Version ${published.published_version} published${added ? `, and ${assistantName ?? 'the assistant'} now declares ${published.tool_name}` : ''}.`);
  });

  /** Downloads the draft on the screen, saved or not, as <tool>.flow.json. */
  const exportFile = () => {
    const draft = toDraft(flow?.name ?? null, nodes, edges);
    const blob = new Blob([JSON.stringify(exportFlow(draft, connections), null, 2)], { type: 'application/json' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = exportFileName(draft);
    a.click();
    URL.revokeObjectURL(url);
  };

  // --- What is shown ---

  // A deleted node leaves no debug behind
  const liveDebug = useMemo(() => new Set([...debugIds].filter((id) => nodes.some((n) => n.id === id))), [debugIds, nodes]);
  const overlay: CanvasOverlay = useMemo(() => ({
    states: shown?.execution.steps ? stepStates(shown.execution.steps) : null,
    invalidId,
    debugIds: liveDebug,
    onToggleDebug: toggleDebug,
  }), [shown, invalidId, liveDebug, toggleDebug]);
  const travelled = useMemo(() => (shown?.execution.steps ? travelledEdges(shown.execution.steps, edges) : null), [shown, edges]);
  const styledEdges = useMemo(() => edges.map((e) => {
    const on = travelled?.has(e.id);
    const isError = e.sourceHandle === ERROR_PORT;
    return {
      ...e,
      style: {
        stroke: on ? '#10b981' : isError ? '#ef4444' : '#6b7280',
        strokeWidth: on ? 2.5 : 1.5,
        strokeDasharray: isError && !on ? '5 4' : undefined,
        opacity: travelled && !on ? 0.4 : 1,
      },
    };
  }), [edges, travelled]);

  const selected = nodes.find((n) => n.id === selectedId) ?? null;
  const trigger = triggerOf();
  const toolName = flow?.tool_name ?? trigger?.name ?? '';

  useEffect(() => {
    if (!loading) onStatus?.({ name: trigger?.name || '(no name)', flowId: flow?.id ?? null, dirty });
  }, [trigger?.name, flow?.id, dirty, loading]);
  const isDeclared = !!declared && !!toolName && declared.includes(toolName);

  const state = flow ? flowState(flow) : 'not published';
  // Saved or not, something the runs do not use yet: Publish stands out in red
  const unpublished = dirty || state !== 'published';
  // The note under the header is read once: Got it hides it in this browser, and the Publish tooltip keeps the gist
  const [publishNoteHidden, setPublishNoteHidden] = useState(() => localStorage.getItem(PUBLISH_NOTE_KEY) === 'hidden');
  const hidePublishNote = () => { localStorage.setItem(PUBLISH_NOTE_KEY, 'hidden'); setPublishNoteHidden(true); };
  const nameTaken = !!trigger?.name && takenNames.includes(trigger.name);
  useEffect(() => {
    registerExport?.(exportFile);
  });

  if (loading) return <div className="m-auto text-sm text-gray-400">Loading the flow…</div>;

  return (
    <div className="flex-1 min-w-0 flex flex-col text-gray-200 bg-[#0b0b0b]">
      <header className="min-h-14 flex flex-wrap items-center gap-2 px-4 py-2 border-b border-[#2d2d2d] bg-[#111]">
        <div className="min-w-0 mr-auto">
          <h2 className="text-sm font-semibold text-white font-mono truncate">{trigger?.name || '(no name)'}</h2>
          <p className="text-xs text-gray-500 truncate">
            {state}
            {flow?.published_version ? ` · version ${flow.published_version}` : ''}
            {dirty ? ' · not saved' : ''}
          </p>
        </div>
        <button className={button} onClick={() => setTesting(true)} disabled={!!busy || nameTaken} title="Saves the draft and runs it with arguments you type">
          <FlaskConical className="w-4 h-4" />Test
        </button>
        <button
          className={unpublished ? publishPending : primary}
          onClick={publish}
          disabled={!!busy || nameTaken || (!unpublished && isDeclared)}
          title={nameTaken ? 'Another flow uses this tool name: rename the Tool (input)'
            : unpublished ? `Saves and publishes the changes: ${assistantName ?? 'the assistant'} then uses them in every conversation` : 'Published: nothing new to publish'}
        >
          <Upload className="w-4 h-4" />{busy === 'publish' ? 'Publishing…' : 'Publish'}
        </button>
      </header>
      {!publishNoteHidden && (
        <div className="flex items-start gap-2 px-4 py-1.5 text-xs text-amber-300/90 bg-amber-500/5 border-b border-[#2d2d2d]">
          <p className="flex-1">
            Once published, <span className="font-medium">{assistantName ?? 'the assistant'}</span> can call this tool in every conversation:
            this channel, its other channels, the chat and the /v1 API. The model picks the arguments, and the flow sends them to your APIs and databases.
          </p>
          <button type="button" onClick={hidePublishNote} aria-label="Hide this note"
                  className="shrink-0 inline-flex items-center gap-1 text-amber-200/80 hover:text-white">
            Got it<X className="w-3.5 h-3.5" />
          </button>
        </div>
      )}
      {nameTaken && (
        <p role="alert" className="px-4 py-2 text-sm text-red-300 bg-red-500/10 border-b border-[#2d2d2d]">
          Another flow already uses the tool name <span className="font-mono">{trigger?.name}</span>. Rename the Tool (input) to test or publish.
        </p>
      )}
      {(error || notice) && (
        <div role={error ? 'alert' : 'status'} className={`flex items-start gap-2 px-4 py-2 text-sm border-b border-[#2d2d2d] ${error ? 'text-red-300 bg-red-500/5' : 'text-emerald-300 bg-emerald-500/5'}`}>
          <span className="flex-1 whitespace-pre-wrap">{error ?? notice}</span>
          <button onClick={() => { setError(null); setNotice(null); }} aria-label="Close message" className="text-gray-500 hover:text-white"><X className="w-4 h-4" /></button>
        </div>
      )}

      <div className="flex-1 min-h-0 flex">
        <aside aria-label="Nodes" className="w-44 shrink-0 p-3 space-y-1.5 border-r border-[#2d2d2d] bg-[#111] overflow-y-auto">
          <p className="text-[11px] font-semibold text-gray-400 uppercase tracking-wider mb-1">Add a node</p>
          {NODE_TYPES.map((t) => {
            const Icon = PALETTE_ICONS[t.type];
            return (
              <button
                key={t.type}
                draggable
                onDragStart={(e) => {
                  e.dataTransfer.setData(DRAG_TYPE, t.type);
                  e.dataTransfer.effectAllowed = 'move';
                }}
                onClick={() => addAtCenter(t.type)}
                title={`${t.hint}. Drag it to the canvas, or click to add it in the middle.`}
                className="w-full flex items-start gap-2 p-2 rounded-md border border-[#2d2d2d] bg-[#1a1a1a] text-left hover:border-emerald-500/50 cursor-grab active:cursor-grabbing"
              >
                <Icon className={`w-4 h-4 mt-0.5 shrink-0 ${t.type === 'tool-output' ? 'text-violet-300' : 'text-emerald-400'}`} />
                <span className="min-w-0">
                  <span className="block text-sm text-gray-200">{t.label}</span>
                  <span className="block text-[11px] text-gray-500">{t.hint}</span>
                </span>
              </button>
            );
          })}
          <p className="pt-2 text-[11px] text-gray-500">Connect an output (right) to an input (left). Select a node or wire and press Delete to remove it.</p>
        </aside>

        <div ref={pane} className="flex-1 min-w-0 relative" onDrop={onDrop} onDragOver={(e) => { e.preventDefault(); e.dataTransfer.dropEffect = 'move'; }}>
          <OverlayContext.Provider value={overlay}>
            <ReactFlow
              nodes={nodes}
              edges={styledEdges}
              nodeTypes={nodeTypes}
              onNodesChange={onNodesChange}
              onEdgesChange={onEdgesChange}
              onConnect={onConnect}
              isValidConnection={(c) => canConnect(c)}
              onNodeClick={(_, n) => { setSelectedId(n.id); setTab('node'); }}
              onPaneClick={() => setSelectedId(null)}
              onBeforeDelete={async ({ nodes: gone, edges: wires }) => ({ nodes: gone.filter((n) => n.id !== TRIGGER_ID), edges: wires })}
              onNodesDelete={(gone) => gone.some((n) => n.id === selectedId) && setSelectedId(null)}
              deleteKeyCode={['Delete', 'Backspace']}
              forceColorMode="dark"
              fitView
              fitViewOptions={{ maxZoom: 1 }}
              minZoom={0.25}
            >
              <Background />
              <Controls orientation="horizontal" />
            </ReactFlow>
          </OverlayContext.Provider>
          {shown && (
            <div className={`absolute left-3 right-3 bottom-3 flex items-start gap-3 p-3 rounded-lg border text-sm shadow-lg shadow-black/50 ${
              shown.execution.status === 'success' ? 'bg-[#0f1a15] border-emerald-500/40' : 'bg-[#1a0f0f] border-red-500/40'}`}>
              <div className="flex-1 min-w-0">
                <p className="font-medium text-white">
                  {shown.source === 'test' ? 'Test' : shown.execution.flow_version === 'draft' ? 'Test of the draft' : `Version ${shown.execution.flow_version}`}
                  {' · '}{shown.execution.status} · {shown.execution.duration_ms} ms
                </p>
                {shown.execution.error && <p className="text-red-300 whitespace-pre-wrap">{shown.execution.error}</p>}
                {shown.execution.result && (
                  <p className="mt-1 text-xs text-gray-400">
                    The model receives: <code className="font-mono text-gray-200 break-all">{shown.execution.result.length > 400 ? `${shown.execution.result.slice(0, 400)}…` : shown.execution.result}</code>
                  </p>
                )}
                <p className="mt-1 text-[11px] text-gray-500">The Debug tab shows the msg.payload each node sent on; select a node to see what it received and gave.</p>
              </div>
              <button onClick={() => setShown(null)} aria-label="Hide the execution" className="text-gray-500 hover:text-white"><X className="w-4 h-4" /></button>
            </div>
          )}
        </div>

        <aside aria-label="Panel" className="w-96 shrink-0 flex flex-col border-l border-[#2d2d2d] bg-[#111]">
          <div role="tablist" className="flex border-b border-[#2d2d2d]">
            {(['node', 'debug', 'executions'] as const).map((t) => (
              <button
                key={t}
                role="tab"
                aria-selected={tab === t}
                onClick={() => setTab(t)}
                className={`flex-1 px-3 py-2 text-sm ${tab === t ? 'text-white border-b-2 border-emerald-500' : 'text-gray-400 hover:text-white'}`}
              >
                {t === 'node' ? 'Node' : t === 'debug' ? `Debug${liveDebug.size ? ` (${liveDebug.size})` : ''}` : 'Executions'}
              </button>
            ))}
          </div>
          <div className="flex-1 overflow-y-auto p-4">
            {tab === 'node' && (selected ? (
              <NodePanel
                key={selected.id}
                node={selected}
                nodes={nodes}
                state={overlay.states?.[selected.id] ?? null}
                connections={connections}
                onConnectionSaved={(c) => setConnections((list) => (list.some((x) => x.id === c.id) ? list.map((x) => (x.id === c.id ? c : x)) : [...list, c]))}
                onTrigger={setTrigger}
                onConfig={setConfig}
                onErrorPort={setErrorPort}
                onRemoveRule={removeRule}
                onDelete={deleteNode}
                onViewTables={viewTables}
                nameTaken={nameTaken}
              />
            ) : (
              <p className="text-sm text-gray-500">Select a node to edit it. The Tool node is the function the model calls.</p>
            ))}
            {tab === 'debug' && (
              <DebugPanel
                execution={shown?.execution ?? null}
                debugIds={liveDebug}
                onClear={() => setDebugIds(new Set())}
                onSelectNode={(id) => {
                  setSelectedId(id);
                  setNodes((list) => list.map((n) => ({ ...n, selected: n.id === id })));
                }}
              />
            )}
            {tab === 'executions' && (flow ? (
              <ExecutionList
                flowId={flow.id}
                selectedId={shown?.execution.id ?? null}
                refreshKey={executionsKey}
                onSelect={(execution) => setShown({ execution, source: 'list' })}
                onOpenThread={onOpenThread}
              />
            ) : (
              <p className="text-sm text-gray-500">Save the flow to see its executions.</p>
            ))}
          </div>
        </aside>
      </div>

      {testing && trigger && (
        <TestDialog
          schema={trigger.parameters}
          last={flow?.last_test_arguments ?? null}
          running={busy === 'test'}
          onClose={() => setTesting(false)}
          onRun={runTest}
        />
      )}
    </div>
  );
};

/** The editor of one flow: a tab of the run workspace of a channel. */
const FlowEditor: React.FC<FlowEditorProps> = (props) => (
  <ReactFlowProvider>
    <Editor {...props} />
  </ReactFlowProvider>
);

export default FlowEditor;
