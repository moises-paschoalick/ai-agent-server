import { describe, expect, it } from 'vitest';
import type { FlowView } from '../types';
import { SETTINGS_TAB, afterClosing, flowsWithoutTab, withDeclaredFlows } from './runTabs';

const flow = (id: string) => ({ id }) as FlowView;

describe('run workspace tabs', () => {
  it('adds the declared flows once, after the ones already open', () => {
    const tabs = [{ key: 'new-1', flowId: null }];
    expect(withDeclaredFlows(tabs, [flow('f1'), flow('f2')], new Set(), {})).toEqual([
      { key: 'new-1', flowId: null }, { key: 'f1', flowId: 'f1' }, { key: 'f2', flowId: 'f2' },
    ]);
    const same = [{ key: 'f1', flowId: 'f1' }];
    expect(withDeclaredFlows(same, [flow('f1')], new Set(), {})).toBe(same);
  });

  it('does not open again a flow saved from a new tab or one the person closed', () => {
    const tabs = [{ key: 'new-1', flowId: null }];
    const statuses = { 'new-1': { name: 'tool_a', flowId: 'f1', dirty: false } };
    expect(withDeclaredFlows(tabs, [flow('f1'), flow('f2')], new Set(['f2']), statuses)).toBe(tabs);
  });

  it('offers only the flows without a tab', () => {
    const tabs = [{ key: 'f1', flowId: 'f1' }, { key: 'new-1', flowId: null }];
    const statuses = { 'new-1': { name: 'x', flowId: 'f3', dirty: true } };
    expect(flowsWithoutTab([flow('f1'), flow('f2'), flow('f3')], tabs, statuses).map((f) => f.id)).toEqual(['f2']);
  });

  it('shows the tab on the left after closing one, and the settings after the last', () => {
    const tabs = [{ key: 'a', flowId: 'a' }, { key: 'b', flowId: 'b' }, { key: 'c', flowId: 'c' }];
    expect(afterClosing(tabs, 'b')).toBe('a');
    expect(afterClosing(tabs, 'a')).toBe('b');
    expect(afterClosing([{ key: 'a', flowId: 'a' }], 'a')).toBe(SETTINGS_TAB);
  });
});
