import React, { useCallback, useEffect, useState } from 'react';
import { RefreshCw } from 'lucide-react';
import { apiService } from '../../services/api';
import type { FlowExecution } from '../../types';
import StatusBadge from '../StatusBadge';
import { textOf } from './ui';

const STATUS: Record<FlowExecution['status'], string> = { success: 'completed', error: 'failed', limit: 'incomplete' };

const when = (seconds: number) => new Date(seconds * 1000).toLocaleString();

/** The executions of a flow, newest first; choosing one shows its path on the canvas. */
const ExecutionList: React.FC<{
  flowId: string;
  selectedId: string | null;
  /** Changes after a test, so the list is read again. */
  refreshKey: number;
  onSelect: (execution: FlowExecution) => void;
  onOpenThread?: (threadId: string) => void;
}> = ({ flowId, selectedId, refreshKey, onSelect, onOpenThread }) => {
  const [items, setItems] = useState<FlowExecution[] | null>(null);
  const [onlyErrors, setOnlyErrors] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    try {
      setItems(await apiService.listFlowExecutions(flowId, onlyErrors));
      setError(null);
    } catch (err) {
      setError(textOf(err, 'Failed to load the executions.'));
    }
  }, [flowId, onlyErrors]);

  useEffect(() => {
    load();
  }, [load, refreshKey]);

  const open = async (e: FlowExecution) => {
    try {
      onSelect(await apiService.getFlowExecution(flowId, e.id));
    } catch (err) {
      setError(textOf(err, 'Failed to load the execution.'));
    }
  };

  return (
    <div className="space-y-2">
      <div className="flex items-center gap-2">
        <label className="flex-1 flex items-center gap-2 text-sm text-gray-300">
          <input type="checkbox" className="accent-emerald-500" checked={onlyErrors} onChange={(e) => setOnlyErrors(e.target.checked)} />
          Only errors
        </label>
        <button type="button" onClick={load} className="p-1.5 rounded text-gray-400 hover:text-white" aria-label="Refresh executions" title="Refresh">
          <RefreshCw className="w-4 h-4" />
        </button>
      </div>
      {error && <p role="alert" className="text-xs text-red-400">{error}</p>}
      {items?.length === 0 && <p className="text-xs text-gray-500">No executions yet. Tests and calls of the model show here.</p>}
      <ul className="space-y-1.5">
        {items?.map((e) => (
          <li key={e.id}>
            <button
              type="button"
              onClick={() => open(e)}
              aria-current={e.id === selectedId}
              className={`w-full text-left p-2.5 rounded-md border transition ${e.id === selectedId ? 'bg-emerald-500/10 border-emerald-500/40' : 'border-[#2d2d2d] hover:bg-[#1f1f1f]'}`}
            >
              <span className="flex items-center gap-2">
                <StatusBadge status={STATUS[e.status]} />
                <span className="text-xs text-gray-300">{e.flow_version === 'draft' ? 'Test of the draft' : `Version ${e.flow_version}`}</span>
                <span className="ml-auto text-[11px] text-gray-500">{e.duration_ms} ms</span>
              </span>
              <span className="block mt-1 text-[11px] text-gray-500">{when(e.started_at)}</span>
              {e.thread_id && <span className="block text-[11px] text-gray-500 font-mono truncate">Thread {e.thread_id}</span>}
              {e.error && <span className="block mt-1 text-xs text-red-300 line-clamp-2">{e.error}</span>}
            </button>
            {e.id === selectedId && e.thread_id && onOpenThread && (
              <button type="button" className="mt-1 text-xs text-sky-400 hover:underline" onClick={() => onOpenThread(e.thread_id!)}>Open the thread</button>
            )}
          </li>
        ))}
      </ul>
    </div>
  );
};

export default ExecutionList;
