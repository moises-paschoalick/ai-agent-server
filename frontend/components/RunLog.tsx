import React, { useCallback, useEffect, useState } from 'react';
import { AlertTriangle, Brain, ChevronDown, ChevronRight, Loader2, MessageSquareText, Plug, Wrench, Workflow } from 'lucide-react';
import { apiService } from '../services/api';
import { RUN_ACTIVE, duration, readable, runSummary, toolFailure } from '../services/runLog';
import type { FlowExecution, RunStep, RunStepToolCall } from '../types';

const KIND_STYLES: Record<string, string> = {
  flow: 'text-emerald-300 bg-emerald-500/10 border-emerald-500/30',
  client: 'text-sky-300 bg-sky-500/10 border-sky-500/30',
  system: 'text-gray-300 bg-[#262626] border-[#3d3d3d]',
  internal: 'text-violet-300 bg-violet-500/10 border-violet-500/30',
  mcp: 'text-teal-300 bg-teal-500/10 border-teal-500/30',
  unknown: 'text-gray-400 bg-[#262626] border-[#3d3d3d]',
};

const KIND_HINTS: Record<string, string> = {
  flow: 'A tool flow, run on the server',
  client: 'Sent to the client to run (requires_action)',
  system: 'A tool of the server, such as the date',
  internal: 'An internal tool of the server',
  mcp: 'A tool of an MCP server, called by the server',
  unknown: 'Not in the audit log',
};

const Code: React.FC<{ label: string; text: string; note?: string }> = ({ label, text, note }) => (
  <div className="min-w-0">
    <span className="block text-[11px] font-semibold text-gray-400 uppercase tracking-wider mb-1">
      {label}{note && <span className="ml-2 normal-case font-normal text-amber-400">{note}</span>}
    </span>
    <pre className="max-h-56 overflow-auto text-xs font-mono text-gray-300 bg-[#0b0b0b] border border-[#2d2d2d] rounded-md p-2 whitespace-pre-wrap break-all">
      {text || '—'}
    </pre>
  </div>
);

/** The nodes a flow went through, read when the tool is opened; a node opens on what it got and gave. */
const FlowNodes: React.FC<{ flowId: string; executionId: string }> = ({ flowId, executionId }) => {
  const [execution, setExecution] = useState<FlowExecution | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [open, setOpen] = useState<number | null>(null);

  useEffect(() => {
    apiService.getFlowExecution(flowId, executionId)
      .then(setExecution)
      .catch((err) => setError(err instanceof Error && err.message ? err.message : 'Failed to read the flow execution.'));
  }, [flowId, executionId]);

  if (error) return <p className="text-xs text-red-400">{error}</p>;
  if (!execution) return <p className="text-xs text-gray-500">Loading the nodes…</p>;
  return (
    <div>
      <span className="block text-[11px] font-semibold text-gray-400 uppercase tracking-wider mb-1">
        Flow nodes · version {execution.flow_version}
      </span>
      {execution.error && <p className="mb-1 text-xs text-red-300 break-words">{execution.error}</p>}
      <ol className="space-y-1">
        {(execution.steps ?? []).map((step, i) => (
          <li key={`${step.node_id}-${i}`} className="rounded-md border border-[#2d2d2d] bg-[#141414]">
            <button type="button" onClick={() => setOpen(open === i ? null : i)} className="w-full flex items-center gap-2 px-2 py-1 text-left text-xs">
              {open === i ? <ChevronDown className="w-3 h-3 text-gray-500" /> : <ChevronRight className="w-3 h-3 text-gray-500" />}
              <span className="font-mono text-gray-200">{step.node_id}</span>
              <span className="text-gray-500">{step.node_type}</span>
              {step.port !== null && <span className={step.port === 'error' ? 'text-red-400' : 'text-gray-500'}>→ {step.port}</span>}
              {step.error && <AlertTriangle className="w-3 h-3 text-red-400" />}
              <span className="ml-auto text-gray-500">{duration(step.duration_ms)}</span>
            </button>
            {open === i && (
              <div className="grid md:grid-cols-2 gap-2 px-2 pb-2">
                {step.error && <p className="md:col-span-2 text-xs text-red-300 break-words">{step.error}</p>}
                <Code label="Input" text={readable(JSON.stringify(step.input))} />
                <Code label="Output" text={readable(JSON.stringify(step.output))} />
              </div>
            )}
          </li>
        ))}
      </ol>
    </div>
  );
};

const ToolRow: React.FC<{ tool: RunStepToolCall }> = ({ tool }) => {
  const [open, setOpen] = useState(false);
  const kind = tool.flow_execution ? 'flow' : tool.kind ?? 'unknown';
  const waiting = tool.function.output === undefined;
  const failed = toolFailure(tool);
  return (
    <li className="rounded-md border border-[#2d2d2d] bg-[#151515]">
      <button type="button" onClick={() => setOpen(!open)} aria-expanded={open} className="w-full flex items-center gap-2 px-2.5 py-1.5 text-left text-xs">
        {open ? <ChevronDown className="w-3.5 h-3.5 text-gray-500" /> : <ChevronRight className="w-3.5 h-3.5 text-gray-500" />}
        {kind === 'flow' ? <Workflow className="w-3.5 h-3.5 text-emerald-400" /> : kind === 'mcp' ? <Plug className="w-3.5 h-3.5 text-teal-300" /> : <Wrench className="w-3.5 h-3.5 text-gray-400" />}
        <span className="font-mono text-sm text-gray-100">{tool.function.name}</span>
        <span className={`px-1.5 py-px rounded border text-[10px] ${KIND_STYLES[kind] ?? KIND_STYLES.unknown}`} title={KIND_HINTS[kind]}>{kind === 'mcp' ? 'MCP' : kind}</span>
        {tool.mcp && <span className="text-gray-500">{tool.mcp.server_label}</span>}
        {waiting ? (
          <span className="inline-flex items-center gap-1 text-sky-300"><Loader2 className="w-3 h-3 animate-spin" />waiting for the result</span>
        ) : failed ? (
          <span className="text-red-400">{failed}</span>
        ) : (
          <span className="text-emerald-400/80">done</span>
        )}
        {tool.duration_ms !== undefined && <span className="ml-auto text-gray-500">{duration(tool.duration_ms)}</span>}
      </button>
      {open && (
        <div className="px-2.5 pb-2.5 space-y-2">
          <div className="grid md:grid-cols-2 gap-2">
            <Code label="Arguments" text={readable(tool.function.arguments)} />
            <Code label="Result" text={waiting ? '' : readable(tool.function.output)} note={tool.function.output_truncated ? 'cut at 16 000 characters' : undefined} />
          </div>
          {tool.flow_execution && <FlowNodes flowId={tool.flow_execution.flow_id} executionId={tool.flow_execution.id} />}
        </div>
      )}
    </li>
  );
};

/**
 * The log of a run, opened from a message of the channel: each model call in order, with the tools it asked for.
 * Read again while the run can still change.
 */
const RunLog: React.FC<{ threadId: string; runId: string; runStatus: string | null }> = ({ threadId, runId, runStatus }) => {
  const [steps, setSteps] = useState<RunStep[] | null>(null);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    try {
      setSteps(await apiService.listRunSteps(threadId, runId));
      setError(null);
    } catch (err) {
      setError(err instanceof Error && err.message ? err.message : 'Failed to read the run log.');
    }
  }, [threadId, runId]);

  useEffect(() => {
    load();
  }, [load, runStatus]);

  const active = runStatus !== null && RUN_ACTIVE.includes(runStatus);
  useEffect(() => {
    if (!active) return;
    const timer = window.setInterval(load, 2000);
    return () => window.clearInterval(timer);
  }, [active, load]);

  if (error) return <p role="alert" className="text-xs text-red-400">{error}</p>;
  if (!steps) return <p className="text-xs text-gray-500">Loading the run log…</p>;

  const summary = runSummary(steps);
  return (
    <section aria-label="Run log" className="rounded-lg border border-[#2d2d2d] bg-[#111] p-3" onClick={(e) => e.stopPropagation()}>
      <header className="flex flex-wrap items-center gap-x-3 gap-y-1 mb-2 text-xs">
        <span className="text-[11px] font-semibold text-gray-300 uppercase tracking-wider">Run log</span>
        {summary.model && <span className="font-mono text-gray-400">{summary.model}</span>}
        <span className="text-gray-500">
          {summary.modelCalls} model call{summary.modelCalls === 1 ? '' : 's'} · {duration(summary.modelMs)}
          {summary.tools > 0 && ` · ${summary.tools} tool${summary.tools === 1 ? '' : 's'} · ${duration(summary.toolMs)}`}
          {summary.tokens > 0 && ` · ${summary.tokens.toLocaleString()} tokens`}
        </span>
        {active && <span className="inline-flex items-center gap-1 text-sky-300"><Loader2 className="w-3 h-3 animate-spin" />running</span>}
      </header>
      {steps.length === 0 ? (
        <p className="text-xs text-gray-500">{active ? 'The model has not answered yet.' : 'The run left no steps: it ended before the model answered.'}</p>
      ) : (
        <ol className="space-y-2">
          {steps.map((step, index) => {
            const tools = step.step_details.tool_calls ?? [];
            const asked = step.type === 'tool_calls';
            return (
              <li key={step.id} className="relative pl-7">
                <span className="absolute left-0 top-0 grid place-items-center w-5 h-5 rounded-full bg-[#1f1f1f] border border-[#3d3d3d] text-[10px] text-gray-400">{index + 1}</span>
                <div className="flex flex-wrap items-center gap-x-2 text-xs">
                  <Brain className="w-3.5 h-3.5 text-amber-300" />
                  <span className="text-gray-200">Model</span>
                  {step.latency_ms !== undefined && <span className="text-gray-500">{duration(step.latency_ms)}</span>}
                  {step.usage && <span className="text-gray-500">· {step.usage.prompt_tokens} in / {step.usage.completion_tokens} out</span>}
                  <span className="text-gray-400">
                    → {asked ? `asked for ${tools.length} tool${tools.length === 1 ? '' : 's'}` : 'answered'}
                  </span>
                </div>
                {asked ? (
                  <ul className="mt-1.5 space-y-1">{tools.map((tool) => <ToolRow key={tool.id} tool={tool} />)}</ul>
                ) : (
                  <p className="mt-1 inline-flex items-center gap-1.5 text-xs text-gray-500">
                    <MessageSquareText className="w-3.5 h-3.5" />This answer goes to the contact in step 3.
                  </p>
                )}
              </li>
            );
          })}
        </ol>
      )}
    </section>
  );
};

export default RunLog;
