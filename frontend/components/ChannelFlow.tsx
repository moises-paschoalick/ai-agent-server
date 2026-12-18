import React, { createContext, useContext, useEffect, useMemo } from 'react';
import { Background, Controls, Handle, NodeProps, Position, ReactFlow, useReactFlow, useViewportStore } from '@xyflow/react';
import { ArrowRight, Bot, MessageSquare, Send, Settings2, Workflow } from 'lucide-react';
import { Channel, ChannelMessage } from '../types';
import { Step, StepNode, Tone, toFlow, toneOf } from '../services/flow';
import StatusBadge from './StatusBadge';

const ICONS = { message: MessageSquare, run: Bot, output: Send };

const BORDERS: Record<Tone, string> = {
  ok: 'border-emerald-500/60',
  active: 'border-sky-500/60',
  error: 'border-red-500/60',
  idle: 'border-[#3d3d3d]',
};

const ConfigureContext = createContext<(step: Step) => void>(() => {});

/**
 * The whole node is a button, so a click, Enter or Space opens the configuration of the step.
 * pointer-events-auto: React Flow turns the mouse off in nodes that cannot be dragged or selected.
 */
/**
 * The Run step is where the logic happens: the assistant and its flows. It stands out from the two steps around it
 * and opens the run workspace, with the flows as tabs.
 */
const RunNodeView: React.FC<{ data: StepNode['data'] }> = ({ data }) => {
  const configure = useContext(ConfigureContext);
  const flows = data.flows ?? null;
  const shown = flows?.slice(0, 3) ?? [];
  const [assistant, threads] = data.lines;
  return (
    <>
      <Handle type="target" position={Position.Left} />
      <button
        onClick={() => configure('run')}
        title={data.error ?? undefined}
        aria-label={`Open the run editor${data.status ? `, ${data.status}` : ''}`}
        className={`nodrag nopan pointer-events-auto group relative flex flex-col w-80 h-52 text-left rounded-xl p-4 cursor-pointer transition
          bg-gradient-to-br from-[#10241c] via-[#141a17] to-[#141414] border-2 ${data.status ? BORDERS[toneOf(data.status)] : 'border-emerald-500/50'}
          shadow-xl shadow-emerald-950/40 ring-1 ring-emerald-400/10 hover:border-emerald-400 hover:ring-emerald-400/30
          focus-visible:outline-2 focus-visible:outline-emerald-400`}
      >
        <span className="absolute -top-2.5 left-4 px-2 py-0.5 rounded-full bg-emerald-500 text-[10px] font-semibold uppercase tracking-wider text-emerald-950">
          Runs the logic
        </span>
        <span className="flex w-full items-center gap-2.5 mb-1.5 text-sm font-semibold text-white">
          <span className="grid place-items-center w-8 h-8 rounded-lg bg-emerald-500/25"><Bot className="w-4 h-4 text-emerald-300" /></span>
          <span className="flex-1 min-w-0">
            <span className="block">{data.title}</span>
            <span className="block text-xs font-normal text-emerald-200/80 truncate">{assistant}</span>
          </span>
        </span>
        <span className="block text-xs text-gray-400">{threads}</span>
        {flows !== null && (
          <span className="flex flex-wrap gap-1 mt-2">
            {flows.length === 0 && <span className="text-xs text-gray-500">No flows yet: create one in the editor</span>}
            {shown.map((f) => (
              <span key={f.name} className="inline-flex items-center gap-1 max-w-[9rem] px-1.5 py-0.5 rounded border border-emerald-500/25 bg-emerald-500/10 text-[11px] font-mono text-emerald-200">
                <Workflow className="w-3 h-3 shrink-0" />
                <span className="truncate">{f.name}</span>
                {!f.published && <span className="w-1.5 h-1.5 rounded-full bg-amber-400 shrink-0" title="Not published" />}
              </span>
            ))}
            {flows.length > shown.length && <span className="text-[11px] text-gray-400 self-center">+{flows.length - shown.length}</span>}
          </span>
        )}
        <span className="mt-auto flex items-center justify-between">
          {data.status ? <StatusBadge status={data.status} /> : <span />}
          <span className="inline-flex items-center gap-1 text-xs font-medium text-emerald-300 group-hover:text-emerald-200">
            Open editor<ArrowRight className="w-3.5 h-3.5 transition group-hover:translate-x-0.5" />
          </span>
        </span>
      </button>
      <Handle type="source" position={Position.Right} />
    </>
  );
};

const StepNodeView: React.FC<NodeProps<StepNode>> = ({ data }) => {
  const configure = useContext(ConfigureContext);
  const Icon = ICONS[data.step];
  if (data.step === 'run') return <RunNodeView data={data} />;
  return (
    <>
      {data.step !== 'message' && <Handle type="target" position={Position.Left} />}
      <button
        onClick={() => configure(data.step)}
        title={data.error ?? undefined}
        aria-label={`Configure ${data.title}${data.status ? `, ${data.status}` : ''}`}
        className={`nodrag nopan pointer-events-auto flex flex-col w-64 h-44 text-left bg-[#1a1a1a] border ${BORDERS[toneOf(data.status)]} rounded-xl p-3.5 shadow-lg shadow-black/40 cursor-pointer hover:bg-[#202020] hover:border-emerald-400 focus-visible:outline-2 focus-visible:outline-emerald-500 transition`}
      >
        <span className="flex w-full items-center gap-2.5 mb-1 text-sm font-semibold text-white">
          <span className="grid place-items-center w-7 h-7 rounded-lg bg-emerald-500/15"><Icon className="w-4 h-4 text-emerald-400" /></span>
          <span className="flex-1">{data.title}</span>
          <Settings2 className="w-3.5 h-3.5 text-gray-500" />
        </span>
        {data.lines.map((line) => (
          <span key={line} className="block w-full mt-1 text-xs text-gray-400 truncate">{line}</span>
        ))}
        {data.status && <span className="block mt-auto"><StatusBadge status={data.status} /></span>}
      </button>
      {data.step !== 'output' && <Handle type="source" position={Position.Right} />}
    </>
  );
};

const FIT = { maxZoom: 1 };

/** Keeps the three steps in view when the window changes size. */
const FitOnResize: React.FC = () => {
  const { fitView } = useReactFlow();
  const width = useViewportStore((s) => s.width);
  useEffect(() => {
    fitView(FIT);
  }, [width, fitView]);
  return null;
};

const nodeTypes = { step: StepNodeView };

interface ChannelFlowProps {
  channel: Channel;
  assistantName: string | null;
  /** Message whose path is shown. */
  message: ChannelMessage | null;
  /** Published flows the assistant declares; null hides the line. */
  flowCount: number | null;
  /** The flows the assistant declares, shown on the Run node; null with flows turned off. */
  flows?: { name: string; published: boolean }[] | null;
  onConfigure: (step: Step) => void;
}

/** The three steps of a channel. The structure is fixed: only panning and zooming. */
const ChannelFlow: React.FC<ChannelFlowProps> = ({ channel, assistantName, message, flowCount, flows = null, onConfigure }) => {
  const { nodes, edges } = useMemo(() => toFlow(channel, assistantName, message, flowCount, flows), [channel, assistantName, message, flowCount, flows]);
  return (
    <ConfigureContext.Provider value={onConfigure}>
      <ReactFlow
        nodes={nodes}
        edges={edges}
        nodeTypes={nodeTypes}
        forceColorMode="dark"
        fitView
        fitViewOptions={FIT}
        minZoom={0.3}
        nodesDraggable={false}
        nodesConnectable={false}
        nodesFocusable={false}
        edgesFocusable={false}
        elementsSelectable={false}
        deleteKeyCode={null}
        zoomOnScroll={false}
        preventScrolling={false}
      >
        <Background />
        <FitOnResize />
        <Controls showInteractive={false} orientation="horizontal" />
      </ReactFlow>
    </ConfigureContext.Provider>
  );
};

export default ChannelFlow;
