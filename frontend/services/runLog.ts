import type { RunStep } from '../types';

/** The totals shown on top of the log: model calls, their time and tokens, and the tools called. */
export function runSummary(steps: RunStep[]) {
  const calls = steps.filter((s) => s.latency_ms !== undefined || s.usage);
  const tools = steps.flatMap((s) => s.step_details.tool_calls ?? []);
  return {
    model: steps.find((s) => s.model)?.model ?? null,
    modelCalls: steps.length,
    modelMs: calls.reduce((sum, s) => sum + (s.latency_ms ?? 0), 0),
    toolMs: tools.reduce((sum, t) => sum + (t.duration_ms ?? 0), 0),
    tokens: steps.reduce((sum, s) => sum + (s.usage?.total_tokens ?? 0), 0),
    tools: tools.length,
  };
}

/** A tool's arguments or result for reading: JSON indented, anything else as it came. */
export function readable(text: string | undefined | null): string {
  if (text === undefined || text === null) return '';
  try {
    return JSON.stringify(JSON.parse(text), null, 2);
  } catch {
    return text;
  }
}

/** "820 ms", "1.4 s". */
export const duration = (ms: number) => (ms < 1000 ? `${ms} ms` : `${(ms / 1000).toFixed(1)} s`);

/** Statuses of a run that can still change: the log reads the steps again while the run is in one. */
export const RUN_ACTIVE = ['queued', 'in_progress', 'requires_action', 'cancelling'];
