import { describe, expect, it } from 'vitest';
import type { FlowView } from '../types';
import { SETTINGS_TAB, afterClosing, flowsWithoutTab, freeName, namesOfOtherFlows, withDeclaredFlows } from './runTabs';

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

describe('tool names of the flows', () => {
  const flow = (id: string, trigger: string, tool: string | null, declared: string | null) =>
    ({ id, trigger: { name: trigger }, tool_name: tool, declared_name: declared } as unknown as FlowView);

  it('lists the names the other flows use', () => {
    const all = [flow('f1', 'novo_nome', 'consultar_pedido', 'consultar_pedido'), flow('f2', 'rascunho', null, 'rascunho')];
    expect(namesOfOtherFlows(all, 'f2')).toEqual(['novo_nome', 'consultar_pedido']);
    expect(namesOfOtherFlows(all, null).sort()).toEqual(['consultar_pedido', 'novo_nome', 'rascunho']);
  });

  it('finds a free name for an imported flow', () => {
    expect(freeName('consultar_pedido', ['outro'])).toBe('consultar_pedido');
    expect(freeName('consultar_pedido', ['consultar_pedido', 'consultar_pedido_2'])).toBe('consultar_pedido_3');
  });
});
