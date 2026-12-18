import React, { createContext, useContext, useEffect, useMemo } from 'react';
import { Background, Controls, Handle, NodeProps, Position, ReactFlow, useReactFlow, useViewportStore } from '@xyflow/react';
import { Bot, MessageSquare, Send, Settings2 } from 'lucide-react';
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
const StepNodeView: React.FC<NodeProps<StepNode>> = ({ data }) => {
  const configure = useContext(ConfigureContext);
  const Icon = ICONS[data.step];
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
  onConfigure: (step: Step) => void;
}

/** The three steps of a channel. The structure is fixed: only panning and zooming. */
const ChannelFlow: React.FC<ChannelFlowProps> = ({ channel, assistantName, message, flowCount, onConfigure }) => {
  const { nodes, edges } = useMemo(() => toFlow(channel, assistantName, message, flowCount), [channel, assistantName, message, flowCount]);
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
