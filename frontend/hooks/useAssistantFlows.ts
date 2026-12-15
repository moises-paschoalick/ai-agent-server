import { useCallback, useEffect, useRef, useState } from 'react';
import { FlowView } from '../types';
import { ApiError, apiService } from '../services/api';
import { declaredNames, flowsOf, publishedCount } from '../services/flows';

export interface AssistantFlows {
  /** False when the server answers 404 on /flows (AGENT_FLOWS_ENABLED=false): nothing about flows is shown. */
  enabled: boolean;
  /** Every flow, and those whose tool the assistant declares. */
  all: FlowView[];
  mine: FlowView[];
  /** Published flows the assistant declares; null while loading or with flows turned off. */
  count: number | null;
  error: string | null;
  reload: () => void;
}

/** The flows of the assistant of a channel: GET /flows crossed with the functions the assistant declares. */
export function useAssistantFlows(assistantId: string | null): AssistantFlows {
  const [state, setState] = useState<Omit<AssistantFlows, 'reload'>>({ enabled: false, all: [], mine: [], count: null, error: null });
  const version = useRef(0);

  const reload = useCallback(async () => {
    const started = ++version.current;
    try {
      const [flows, assistant] = await Promise.all([
        apiService.listFlows(),
        assistantId ? apiService.getAssistant(assistantId).catch(() => null) : Promise.resolve(null),
      ]);
      if (started !== version.current) return;
      const declared = declaredNames(assistant?.tools);
      setState({ enabled: true, all: flows, mine: flowsOf(flows, declared), count: publishedCount(flows, declared), error: null });
    } catch (err) {
      if (started !== version.current) return;
      if (err instanceof ApiError && err.status === 404) {
        setState({ enabled: false, all: [], mine: [], count: null, error: null });
      } else {
        setState((prev) => ({ ...prev, error: err instanceof Error && err.message ? err.message : 'Failed to load the flows.' }));
      }
    }
  }, [assistantId]);

  useEffect(() => {
    reload();
  }, [reload]);

  return { ...state, reload };
}
