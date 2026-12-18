import React, { createContext, useContext, useEffect } from 'react';
import { Handle, NodeProps, Position, useUpdateNodeInternals } from '@xyflow/react';
import { Bug, Database, Globe, ListTree, LogIn, LogOut, PencilLine, Wrench } from 'lucide-react';
import type { Tone } from '../../services/flow';
import { ERROR_PORT, FlowNode, StepState, TriggerNode, labelOf, outputCount } from '../../services/flows';

/** What the canvas paints over the nodes: the states of a test or execution, and the node the backend refused. */
export interface CanvasOverlay {
  states: Record<string, StepState> | null;
  invalidId: string | null;
  /** Nodes whose output shows in the Debug tab. */
  debugIds: Set<string>;
  onToggleDebug: (id: string) => void;
}

export const OverlayContext = createContext<CanvasOverlay>({ states: null, invalidId: null, debugIds: new Set(), onToggleDebug: () => {} });

/** Turns the debug of a node on or off; nodrag so a click does not start a drag or select the node. */
const DebugButton: React.FC<{ id: string }> = ({ id }) => {
  const { debugIds, onToggleDebug } = useContext(OverlayContext);
  const on = debugIds.has(id);
  return (
    <button
      type="button"
      onClick={(e) => {
        e.stopPropagation();
        onToggleDebug(id);
      }}
      aria-pressed={on}
      aria-label={`Debug ${id}`}
      title={on ? 'Debug on: its output shows in the Debug tab. Click to turn off.' : 'Show the output of this node in the Debug tab'}
      className={`nodrag nopan ml-auto grid place-items-center w-6 h-6 shrink-0 rounded-md border transition ${
        on ? 'bg-amber-500/20 border-amber-500/60 text-amber-300' : 'border-transparent text-gray-500 hover:text-amber-300 hover:border-[#3d3d3d]'}`}
    >
      <Bug className="w-3.5 h-3.5" />
    </button>
  );
};

const ICONS: Record<string, React.FC<{ className?: string }>> = {
  'http-request': Globe,
  postgres: Database,
  switch: ListTree,
  set: PencilLine,
  'tool-output': LogOut,
};

/** The ends of a flow stand apart: the Tool (input) where the model's call comes in, the Tool (output) that answers it. */
const ACCENTS: Record<string, { icon: string; badge: string; edge: string }> = {
  input: { icon: 'bg-sky-500/15 text-sky-300', badge: 'text-sky-300 border-sky-500/40', edge: 'border-l-4 border-l-sky-500/70' },
  output: { icon: 'bg-violet-500/15 text-violet-300', badge: 'text-violet-300 border-violet-500/40', edge: 'border-l-4 border-l-violet-500/70' },
};

const BORDERS: Record<Tone, string> = {
  ok: 'border-emerald-500/70',
  active: 'border-sky-500/60',
  error: 'border-red-500/70',
  idle: 'border-[#3d3d3d]',
};

/** The tone of a node: its state in the execution shown, dimmed when the execution did not reach it. */
function useTone(id: string): { tone: Tone; dim: boolean; invalid: boolean } {
  const { states, invalidId } = useContext(OverlayContext);
  const state = states?.[id];
  return { tone: state?.tone ?? 'idle', dim: !!states && !state, invalid: invalidId === id };
}

const shell = (tone: Tone, dim: boolean, invalid: boolean, selected: boolean) =>
  `w-56 bg-[#1a1a1a] border ${BORDERS[tone]} rounded-xl shadow-lg shadow-black/40 transition ${dim ? 'opacity-40' : ''} ${
    invalid ? 'ring-2 ring-red-500' : selected ? 'ring-2 ring-emerald-500/70' : ''}`;

const Title: React.FC<{ id: string; icon: React.FC<{ className?: string }>; title: string; subtitle: string; end?: 'input' | 'output' }> = ({ id, icon: Icon, title, subtitle, end }) => (
  <div className="flex items-center gap-2 px-3 pt-2.5">
    <span className={`grid place-items-center w-7 h-7 shrink-0 rounded-lg ${end ? ACCENTS[end].icon : 'bg-emerald-500/15 text-emerald-400'}`}><Icon className="w-4 h-4" /></span>
    <span className="min-w-0">
      <span className="flex items-center gap-1.5 text-sm font-semibold text-white truncate">
        {title}
        {end && <span className={`px-1 rounded border text-[9px] font-bold uppercase tracking-wider ${ACCENTS[end].badge}`}>{end === 'input' ? 'in' : 'out'}</span>}
      </span>
      <span className="block text-[11px] text-gray-500 font-mono truncate">{subtitle}</span>
    </span>
    <DebugButton id={id} />
  </div>
);

export const TriggerNodeView: React.FC<NodeProps<TriggerNode>> = ({ id, data, selected }) => {
  const { tone, dim, invalid } = useTone(id);
  const args = Object.keys(data.trigger.parameters?.properties ?? {});
  return (
    <div className={`${shell(tone, dim, invalid, selected)} ${ACCENTS.input.edge}`}>
      <Title id={id} icon={LogIn} title="Tool (input)" subtitle={data.trigger.name || '(no name)'} end="input" />
      <p className="px-3 pt-1.5 pb-2.5 text-xs text-gray-400 truncate">{args.length ? `Arguments: ${args.join(', ')}` : 'No arguments'}</p>
      <Handle type="source" position={Position.Right} id="0" />
    </div>
  );
};

/** One line saying what the node does. */
function summary(n: FlowNode['data']): string {
  const c = n.config ?? {};
  switch (n.nodeType) {
    case 'http-request':
      return `${(c.method ?? 'GET').toUpperCase()} ${c.connection ? c.path ?? '/' : c.url || '(no URL)'}`;
    case 'postgres':
      return (c.sql ?? '').trim().split('\n')[0] || '(no SQL)';
    case 'switch':
      return c.property || '(no property)';
    case 'set':
      return `${(c.operations ?? []).length} operation(s)`;
    case 'tool-output':
      return c.path || 'msg.payload';
    default:
      return '';
  }
}

/** A rule as its output label: "eq 200", "else". */
const ruleLabel = (rule: any) => (rule?.op === 'else' ? 'else' : `${rule?.op ?? '?'} ${rule?.value === undefined ? '' : JSON.stringify(rule.value)}`.trim());

const ROW = 22;

export const FlowNodeView: React.FC<NodeProps<FlowNode>> = ({ id, data, selected }) => {
  const { tone, dim, invalid } = useTone(id);
  const outputs = outputCount(data.nodeType, data.config);
  const rules: any[] = data.nodeType === 'switch' && Array.isArray(data.config.rules) ? data.config.rules : [];
  const update = useUpdateNodeInternals();
  // A Switch with more or fewer rules, or an error port turned on or off, changes the handles
  useEffect(() => {
    update(id);
  }, [id, outputs, data.errorPort, update]);
  const { states } = useContext(OverlayContext);
  const state = states?.[id];
  const ports = data.nodeType === 'switch' ? rules.map(ruleLabel) : Array.from({ length: outputs }, () => '');
  return (
    <div className={`${shell(tone, dim, invalid, selected)} ${data.nodeType === 'tool-output' ? ACCENTS.output.edge : ''}`}>
      <Handle type="target" position={Position.Left} />
      <Title id={id} icon={ICONS[data.nodeType] ?? Wrench} title={labelOf(data.nodeType)} subtitle={id} end={data.nodeType === 'tool-output' ? 'output' : undefined} />
      <p className="px-3 pt-1.5 text-xs text-gray-400 truncate font-mono" title={summary(data)}>{summary(data)}</p>
      {state && (
        <p className={`px-3 pt-1 text-[11px] truncate ${state.tone === 'error' ? 'text-red-300' : 'text-emerald-300'}`} title={state.error ?? undefined}>
          {state.error ? state.error : `ok · ${state.durationMs} ms${state.port && state.port !== '0' ? ` · output ${state.port}` : ''}`}
        </p>
      )}
      <div className="pt-1.5 pb-2">
        {ports.map((label, i) => (
          <div key={i} className="relative flex items-center justify-end pr-3 text-[11px] text-gray-500 font-mono" style={{ height: ROW }}>
            {label && <span className="truncate max-w-[11rem]">{label}</span>}
            <Handle type="source" position={Position.Right} id={String(i)} style={{ top: ROW / 2 }} />
          </div>
        ))}
        {data.errorPort && (
          <div className="relative flex items-center justify-end pr-3 text-[11px] text-red-400" style={{ height: ROW }}>
            error
            <Handle type="source" position={Position.Right} id={ERROR_PORT} style={{ top: ROW / 2, background: '#ef4444' }} />
          </div>
        )}
      </div>
    </div>
  );
};

export const nodeTypes = { trigger: TriggerNodeView, flow: FlowNodeView };
