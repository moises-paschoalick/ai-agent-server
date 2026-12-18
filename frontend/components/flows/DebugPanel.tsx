import React, { useState } from 'react';
import { Bug, Check, Copy } from 'lucide-react';
import type { FlowExecution } from '../../types';
import { DebugEntry, debugEntries, labelOf } from '../../services/flows';

const json = (value: any) => (value === undefined ? 'undefined' : JSON.stringify(value, null, 2));

const CopyButton: React.FC<{ value: any }> = ({ value }) => {
  const [copied, setCopied] = useState(false);
  return (
    <button
      type="button"
      onClick={async () => {
        try {
          await navigator.clipboard.writeText(typeof value === 'string' ? value : json(value));
          setCopied(true);
          setTimeout(() => setCopied(false), 1200);
        } catch {
          // the browser refused the clipboard
        }
      }}
      className="p-1 rounded text-gray-500 hover:text-white"
      aria-label="Copy JSON"
      title="Copy JSON"
    >
      {copied ? <Check className="w-3.5 h-3.5 text-emerald-400" /> : <Copy className="w-3.5 h-3.5" />}
    </button>
  );
};

const Entry: React.FC<{ entry: DebugEntry; onSelect: (id: string) => void }> = ({ entry, onSelect }) => {
  const [full, setFull] = useState(false);
  const isResult = entry.nodeType === 'tool-output';
  const shown = full ? entry.output : entry.payload;
  const label = entry.truncated ? 'preview (cut at 64 KB)' : full ? (isResult ? 'result' : 'msg') : isResult ? 'result' : entry.error ? 'msg.payload received' : 'msg.payload';
  return (
    <li className={`rounded-md border ${entry.error ? 'border-red-500/40 bg-red-500/5' : 'border-[#2d2d2d] bg-[#151515]'}`}>
      <div className="flex items-center gap-2 px-2.5 pt-2">
        <span className="text-[11px] text-gray-500 font-mono w-5 text-right">{entry.index}</span>
        <button type="button" onClick={() => onSelect(entry.nodeId)} className="min-w-0 text-left hover:underline" title="Select the node">
          <span className="text-sm text-gray-200 font-mono">{entry.nodeId}</span>
          <span className="ml-1.5 text-[11px] text-gray-500">{entry.nodeType === 'tool' ? 'Tool (input)' : labelOf(entry.nodeType)}</span>
        </button>
        <span className="ml-auto text-[11px] text-gray-500 whitespace-nowrap">
          {entry.port && entry.port !== '0' ? `output ${entry.port} · ` : ''}{entry.durationMs} ms
        </span>
      </div>
      {entry.error && <p className="px-2.5 pt-1 text-xs text-red-300 whitespace-pre-wrap">{entry.error}</p>}
      <div className="flex items-center gap-2 px-2.5 pt-1.5">
        <span className="text-[11px] font-semibold text-amber-300/90 font-mono">{label}</span>
        {!isResult && !entry.truncated && entry.output && (
          <button type="button" onClick={() => setFull(!full)} className="text-[11px] text-sky-400 hover:underline">
            {full ? 'only msg.payload' : 'whole msg'}
          </button>
        )}
        <span className="ml-auto"><CopyButton value={shown} /></span>
      </div>
      <pre className="mx-2.5 mb-2.5 mt-1 max-h-72 overflow-auto text-xs font-mono text-gray-300 bg-[#0e0e0e] border border-[#262626] rounded p-2 whitespace-pre-wrap break-all">
        {typeof shown === 'string' && entry.truncated ? shown : json(shown)}
      </pre>
    </li>
  );
};

/**
 * What left each node in the execution shown, like the debug sidebar of Node-RED: the nodes with debug on (bug
 * button), or every node when none is on.
 */
const DebugPanel: React.FC<{
  execution: FlowExecution | null;
  debugIds: Set<string>;
  onSelectNode: (id: string) => void;
  onClear: () => void;
}> = ({ execution, debugIds, onSelectNode, onClear }) => {
  if (!execution) {
    return (
      <div className="space-y-2 text-sm text-gray-500">
        <p>Run <span className="text-gray-300">Test</span>, or choose an execution in the Executions tab, to see what each node sent on.</p>
        <p className="flex items-center gap-1.5">
          <Bug className="w-4 h-4 text-amber-300" />
          The bug on a node shows only the nodes you choose; with none on, every node shows.
        </p>
      </div>
    );
  }
  const entries = debugEntries(execution.steps ?? [], debugIds);
  return (
    <div className="space-y-2">
      <div className="flex items-center gap-2">
        <p className="flex-1 text-xs text-gray-400">
          {execution.flow_version === 'draft' ? 'Test of the draft' : `Version ${execution.flow_version}`} · {execution.status} ·{' '}
          {debugIds.size === 0 ? 'every node' : `${debugIds.size} node(s) with debug on`}
        </p>
        {debugIds.size > 0 && (
          <button type="button" onClick={onClear} className="text-xs text-sky-400 hover:underline">Show every node</button>
        )}
      </div>
      {entries.length === 0 && (
        <p className="text-xs text-gray-500">The nodes with debug on did not run in this execution.</p>
      )}
      <ul className="space-y-2">
        {entries.map((e) => <Entry key={`${e.index}-${e.nodeId}`} entry={e} onSelect={onSelectNode} />)}
      </ul>
    </div>
  );
};

export default DebugPanel;
