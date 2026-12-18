import type { FlowView } from '../types';

/** A flow open as a tab of the run workspace; `flowId` is null for a new flow until it is saved. */
export interface FlowTab {
  key: string;
  flowId: string | null;
}

/** What each open editor reports: its name, its id once saved and whether it has unsaved changes. */
export interface TabStatus {
  name: string;
  flowId: string | null;
  dirty: boolean;
}

export const SETTINGS_TAB = 'settings';
export const DATABASES_TAB = 'databases';

/** The id a tab has now: the one it opened with, or the one its editor got when a new flow was saved. */
export const tabFlowId = (tab: FlowTab, statuses: Record<string, TabStatus>) => statuses[tab.key]?.flowId ?? tab.flowId;

/**
 * The tabs with the flows the assistant declares added at the end, in their order, keeping the ones already open
 * (also a new flow already saved) and leaving out the ones the person closed.
 */
export function withDeclaredFlows(tabs: FlowTab[], declared: FlowView[], closed: Set<string>,
                                  statuses: Record<string, TabStatus>): FlowTab[] {
  const open = new Set(tabs.map((t) => tabFlowId(t, statuses)).filter((id): id is string => id !== null));
  const added = declared.filter((f) => !open.has(f.id) && !closed.has(f.id)).map((f) => ({ key: f.id, flowId: f.id }));
  return added.length ? [...tabs, ...added] : tabs;
}

/** The flows that can still be opened from "Open another flow": every flow without a tab. */
export function flowsWithoutTab(all: FlowView[], tabs: FlowTab[], statuses: Record<string, TabStatus>): FlowView[] {
  const open = new Set(tabs.map((t) => tabFlowId(t, statuses)));
  return all.filter((f) => !open.has(f.id));
}

/** The tab shown after closing `key`: the one to its left, else the next, else the settings. */
export function afterClosing(tabs: FlowTab[], key: string): string {
  const index = tabs.findIndex((t) => t.key === key);
  const rest = tabs.filter((t) => t.key !== key);
  if (!rest.length) return SETTINGS_TAB;
  return rest[Math.max(0, index - 1)].key;
}

/** Tool names a flow cannot take: those of every other flow (its draft, its published tool, the name assistants declare). */
export function namesOfOtherFlows(all: FlowView[], flowId: string | null): string[] {
  return [...new Set(all.filter((f) => f.id !== flowId)
    .flatMap((f) => [f.trigger.name, f.tool_name, f.declared_name])
    .filter((n): n is string => !!n))];
}

/** The name, or the first `<name>_2`, `<name>_3`… that no other flow uses (an imported flow named like one here). */
export function freeName(name: string, taken: string[]): string {
  if (!taken.includes(name)) return name;
  const base = name.slice(0, 60);
  for (let i = 2; ; i++) {
    const candidate = `${base}_${i}`;
    if (!taken.includes(candidate)) return candidate;
  }
}
