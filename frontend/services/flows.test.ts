import { describe, expect, it } from 'vitest';
import {
  argumentsOf, canConnect, debugEntries, exportFileName, exportFlow, importFlow, citedNode, danglingEdges, declaredNames, flowState, flowsOf, newDraft, newNodeId, outputCount, publishedCount,
  looseText, looseValue, schemaOf, stepStates, testArguments, toCanvas, toDraft, travelledEdges, withFunction, withoutFunction, withoutRule, flowToolStates,
} from './flows';
import { expressionOptions, msgFieldsOf, parameterValue, unknownExpressions } from './flows';
import type { FlowConnection, FlowDraft, FlowStep, FlowView } from '../types';
import type { EditorNode, FlowNode } from './flows';

const draft: FlowDraft = {
  name: 'Pedidos',
  trigger: {
    name: 'consultar_pedido', description: 'Looks up an order', position: { x: 0, y: 0 },
    parameters: { type: 'object', properties: { id: { type: 'string' } }, required: ['id'] },
  },
  nodes: [
    { id: 'http_1', type: 'http-request', config: { url: 'https://api.example.com/orders/{{msg.payload.id}}' }, error_port: true, position: { x: 300, y: 0 } },
    { id: 'switch_1', type: 'switch', config: { property: 'msg.statusCode', rules: [{ op: 'eq', value: 200 }, { op: 'eq', value: 404 }, { op: 'else' }] }, position: { x: 600, y: 0 } },
    { id: 'set_1', type: 'set', config: { operations: [{ op: 'set', path: 'msg.payload', value: 'not found' }] }, position: { x: 900, y: 120 } },
    { id: 'output_1', type: 'tool-output', config: { path: 'msg.payload' }, position: { x: 1200, y: 0 } },
  ],
  edges: [
    { source: 'trigger', source_port: '0', target: 'http_1' },
    { source: 'http_1', source_port: '0', target: 'switch_1' },
    { source: 'http_1', source_port: 'error', target: 'set_1' },
    { source: 'switch_1', source_port: '0', target: 'output_1' },
    { source: 'switch_1', source_port: '1', target: 'set_1' },
    { source: 'set_1', source_port: '0', target: 'output_1' },
  ],
};

const step = (node_id: string, port: string | null, error: string | null = null): FlowStep =>
  ({ node_id, node_type: 'x', port, input: { in: node_id }, output: { out: node_id }, duration_ms: 1, error });

const view = (over: Partial<FlowView>): FlowView => ({
  ...draft, id: 'flw_1', status: 'published', published_version: 1, tool_name: 'consultar_pedido', declared_name: 'consultar_pedido', draft_changed: false, versions: [],
  last_test_arguments: null, created_at: 1, updated_at: 1, ...over,
});

describe('flows', () => {
  it('goes from the API to the canvas and back without losing anything', () => {
    const { nodes, edges } = toCanvas(draft);
    expect(nodes[0]).toMatchObject({ id: 'trigger', type: 'trigger', deletable: false });
    expect(nodes.map((n) => n.id)).toEqual(['trigger', 'http_1', 'switch_1', 'set_1', 'output_1']);
    expect(edges.find((e) => e.source === 'http_1' && e.target === 'set_1')?.sourceHandle).toBe('error');
    expect(toDraft('Pedidos', nodes, edges)).toEqual(draft);
  });

  it('places nodes without a position and defaults the port of an edge', () => {
    const { nodes, edges } = toCanvas({ ...draft, nodes: draft.nodes.map((n) => ({ ...n, position: null })), edges: [{ source: 'trigger', target: 'http_1' }] });
    expect(nodes.slice(1).map((n) => n.position.x)).toEqual([300, 600, 900, 1200]);
    expect(edges[0].sourceHandle).toBe('0');
    expect(toDraft(null, nodes, edges).edges).toEqual([{ source: 'trigger', source_port: '0', target: 'http_1' }]);
  });

  it('gives a Switch one output per rule', () => {
    expect(outputCount('switch', draft.nodes[1].config)).toBe(3);
    expect(outputCount('switch', {})).toBe(0);
    expect(outputCount('http-request', {})).toBe(1);
    expect(outputCount('tool-output', {})).toBe(0);
  });

  it('keeps the edges of the first rules when one is added, and moves them up when one is removed', () => {
    const { nodes, edges } = toCanvas(draft);
    const more = nodes.map((n) => (n.id === 'switch_1' && n.type === 'flow'
      ? { ...n, data: { ...(n as FlowNode).data, config: { ...(n as FlowNode).data.config, rules: [...(n as FlowNode).data.config.rules, { op: 'eq', value: 500 }] } } } : n)) as EditorNode[];
    expect(danglingEdges(edges, more)).toEqual([]);

    const fewer = withoutRule(edges, 'switch_1', 0);
    expect(fewer.filter((e) => e.source === 'switch_1').map((e) => [e.sourceHandle, e.target])).toEqual([['0', 'set_1']]);
    expect(fewer).toHaveLength(edges.length - 1);
  });

  it('finds edges whose output is gone', () => {
    const { nodes, edges } = toCanvas(draft);
    const noErrorPort = nodes.map((n) => (n.id === 'http_1' ? { ...n, data: { ...n.data, errorPort: false } } : n)) as EditorNode[];
    expect(danglingEdges(edges, noErrorPort).map((e) => e.id)).toEqual(['http_1:error->set_1']);
    expect(danglingEdges(edges, nodes.filter((n) => n.id !== 'set_1')).map((e) => e.target)).toEqual(['set_1', 'set_1', 'output_1']);
  });

  it('names new nodes and refuses edges into the trigger', () => {
    expect(newNodeId('http-request', [{ id: 'http_1' }])).toBe('http_2');
    expect(newNodeId('tool-output', [])).toBe('output_1');
    expect(canConnect({ source: 'http_1', target: 'trigger' })).toBe(false);
    expect(canConnect({ source: 'http_1', target: 'http_1' })).toBe(false);
    expect(canConnect({ source: 'trigger', target: 'http_1' })).toBe(true);
  });

  it('finds the node cited by the backend', () => {
    expect(citedNode("Node 'http_1' (http-request): url is required")).toBe('http_1');
    expect(citedNode("Edge 'switch_1':3 -> 'output_1': node 'switch_1' (switch) has no output 3")).toBe('switch_1');
    expect(citedNode('trigger.name is required')).toBeNull();
  });

  it('keeps the argument list and the JSON Schema in sync', () => {
    const { args, editable } = argumentsOf(draft.trigger.parameters);
    expect(editable).toBe(true);
    expect(args).toEqual([{ name: 'id', type: 'string', description: '', required: true }]);
    expect(schemaOf(args)).toEqual(draft.trigger.parameters);

    const added = schemaOf([...args, { name: 'cpf', type: 'string', description: 'Tax id', required: false }]);
    expect(added).toEqual({ type: 'object', properties: { id: { type: 'string' }, cpf: { type: 'string', description: 'Tax id' } }, required: ['id'] });
    expect(argumentsOf(added).args[1]).toEqual({ name: 'cpf', type: 'string', description: 'Tax id', required: false });
    expect(schemaOf([{ name: 'id', type: 'string', description: '', required: false }])).toEqual({ type: 'object', properties: { id: { type: 'string' } } });
  });

  it('marks a schema the list cannot show, and keeps what the list does not edit', () => {
    const withEnum = { type: 'object', properties: { size: { type: 'string', enum: ['S', 'M'] } } };
    expect(argumentsOf(withEnum).editable).toBe(false);
    expect(schemaOf(argumentsOf(withEnum).args, withEnum).properties.size.enum).toEqual(['S', 'M']);
    expect(argumentsOf({ type: 'object', properties: {}, anyOf: [] }).editable).toBe(false);
    expect(argumentsOf(null)).toEqual({ args: [], editable: true });
  });

  it('fills the test form with the last arguments', () => {
    const schema = { type: 'object', properties: { id: { type: 'string' }, n: { type: 'integer' }, ok: { type: 'boolean' } } };
    expect(testArguments(schema, { id: 'A1' })).toEqual({ id: 'A1', n: null, ok: false });
  });

  it('turns the steps into states and travelled edges', () => {
    const { edges } = toCanvas(draft);
    const steps = [step('trigger', '0'), step('http_1', '0'), step('switch_1', '1'), step('set_1', '0'), step('output_1', null)];
    const states = stepStates(steps);
    expect(Object.keys(states)).toEqual(['trigger', 'http_1', 'switch_1', 'set_1', 'output_1']);
    expect(states.switch_1).toMatchObject({ tone: 'ok', port: '1', input: { in: 'switch_1' } });
    expect([...travelledEdges(steps, edges)].sort()).toEqual(['http_1:0->switch_1', 'set_1:0->output_1', 'switch_1:1->set_1', 'trigger:0->http_1']);

    const failed = [step('trigger', '0'), step('http_1', null, 'Blocked destination')];
    expect(stepStates(failed).http_1.tone).toBe('error');
    expect([...travelledEdges(failed, edges)]).toEqual(['trigger:0->http_1']);
  });

  it('lists the flows of an assistant with their state', () => {
    const tools = [{ type: 'function', function: { name: 'consultar_pedido' } }, { type: 'code_interpreter' }];
    expect(declaredNames(tools)).toEqual(['consultar_pedido']);
    const flows = [view({}), view({ id: 'flw_2', tool_name: null, declared_name: 'outra', status: 'draft', trigger: { ...draft.trigger, name: 'outra' } }),
      view({ id: 'flw_3', draft_changed: true, tool_name: 'abrir_chamado', declared_name: 'abrir_chamado', trigger: { ...draft.trigger, name: 'abrir_chamado' } })];
    expect(flowsOf(flows, ['consultar_pedido', 'abrir_chamado']).map((f) => f.id)).toEqual(['flw_1', 'flw_3']);
    expect(publishedCount(flows, ['consultar_pedido', 'abrir_chamado'])).toBe(2);
    expect(publishedCount(flows, [])).toBe(0);
    expect(flows.map(flowState)).toEqual(['published', 'not published', 'draft changes']);
  });

  it('names the flows an assistant can declare, a published flow winning over a draft', () => {
    const states = flowToolStates([
      view({}),
      view({ id: 'flw_2', tool_name: null, status: 'draft', declared_name: 'consultar_pedido', trigger: { ...draft.trigger, name: 'consultar_pedido' } }),
      view({ id: 'flw_3', tool_name: null, status: 'draft', declared_name: 'antigo', trigger: { ...draft.trigger, name: 'renomeado' } }),
      view({ id: 'flw_4', tool_name: null, status: 'draft', declared_name: null, trigger: { ...draft.trigger, name: 'rascunho' } }),
    ]);
    expect(states).toEqual({ consultar_pedido: { state: 'published', flowId: 'flw_1' }, antigo: { state: 'not published', flowId: 'flw_3' },
      rascunho: { state: 'not published', flowId: 'flw_4' } });
  });

  it('declares the function in the assistant once, and removes it', () => {
    const tools = [{ type: 'function', function: { name: 'get_weather' } }];
    const added = withFunction(tools, draft.trigger.name)!;
    // Only the name: the server writes the flow's description and arguments
    expect(added[1]).toEqual({ type: 'function', function: { name: 'consultar_pedido' } });
    expect(withFunction(added, 'consultar_pedido')).toBeNull();
    expect(withFunction(tools, '')).toBeNull();
    expect(withoutFunction(added, 'consultar_pedido')).toEqual(tools);
  });

  it('starts a new flow with the trigger and a Tool output', () => {
    const { nodes, edges } = toCanvas(newDraft('nova_tool'));
    expect(nodes.map((n) => n.type)).toEqual(['trigger', 'flow']);
    expect(edges.map((e) => e.id)).toEqual(['trigger:0->output_1']);
  });

  it('keeps the type of a typed value, and its text round trip', () => {
    expect(looseValue('200')).toBe(200);
    expect(looseValue('true')).toBe(true);
    expect(looseValue('{"a":1}')).toEqual({ a: 1 });
    expect(looseValue('{{msg.payload.id}}')).toBe('{{msg.payload.id}}');
    expect(looseValue('not found')).toBe('not found');
    expect(looseValue('"200"')).toBe('200');
    expect(looseValue('12 items')).toBe('12 items');
    for (const v of [200, true, null, { a: 1 }, [1], 'not found', '200', '{{msg.x}}', '12 items', '']) {
      expect(looseValue(looseText(v))).toEqual(v);
    }
  });

  it('makes a debug entry per node with debug on, with the payload that left it', () => {
    const steps: FlowStep[] = [
      { node_id: 'trigger', node_type: 'tool', port: '0', input: { id: 'A1' }, output: { payload: { id: 'A1' } }, duration_ms: 0, error: null },
      { node_id: 'http_1', node_type: 'http-request', port: '0', input: { payload: { id: 'A1' } }, output: { statusCode: 404, payload: { error: 'nf' } }, duration_ms: 12, error: null },
      { node_id: 'switch_1', node_type: 'switch', port: '1', input: {}, output: { truncated: true, bytes: 70000, preview: '{"payload":' }, duration_ms: 0, error: null },
      { node_id: 'output_1', node_type: 'tool-output', port: null, input: { payload: 'x' }, output: { found: false }, duration_ms: 0, error: null },
    ];
    const all = debugEntries(steps, new Set());
    expect(all.map((e) => [e.index, e.nodeId])).toEqual([[1, 'trigger'], [2, 'http_1'], [3, 'switch_1'], [4, 'output_1']]);
    expect(all[1]).toMatchObject({ payload: { error: 'nf' }, output: { statusCode: 404, payload: { error: 'nf' } }, port: '0', durationMs: 12 });
    expect(all[2]).toMatchObject({ truncated: true, payload: '{"payload":' });
    expect(all[3].payload).toEqual({ found: false });

    expect(debugEntries(steps, new Set(['http_1'])).map((e) => e.nodeId)).toEqual(['http_1']);
    const failed = debugEntries([{ node_id: 'pg', node_type: 'postgres', port: null, input: { payload: { id: 1 } }, output: null, duration_ms: 3, error: 'timeout' } as FlowStep], new Set());
    expect(failed[0]).toMatchObject({ error: 'timeout', payload: { id: 1 }, output: null });
  });

  it('exports a flow with the connections it names, and imports it back mapping them by name', () => {
    const conn = (id: string, name: string, type: 'http' | 'postgres') => ({ id, name, type, secret_set: true } as FlowConnection);
    const withConn: FlowDraft = { ...draft, nodes: [
      { ...draft.nodes[0], config: { connection: 'fconn_a', path: '/orders/{{msg.payload.id}}' } },
      { id: 'pg_1', type: 'postgres', config: { connection: 'fconn_b', sql: 'select 1' } },
      ...draft.nodes.slice(1),
    ] };
    const file = exportFlow(withConn, [conn('fconn_a', 'Orders API', 'http'), conn('fconn_b', 'Shop', 'postgres'), conn('fconn_c', 'Other', 'http')],
      new Date('2026-12-14T00:00:00Z'));
    expect(file).toMatchObject({ format: 'agent-server.flow', version: 1, exported_at: '2026-12-14T00:00:00.000Z' });
    expect(file.connections.map((c) => [c.id, c.name, c.type])).toEqual([['fconn_a', 'Orders API', 'http'], ['fconn_b', 'Shop', 'postgres']]);
    expect(JSON.stringify(file)).not.toContain('secret');
    expect(exportFileName(withConn)).toBe('consultar_pedido.flow.json');

    // Another server: the HTTP connection exists with another id, the Postgres one does not
    const { draft: back, missing } = importFlow(JSON.parse(JSON.stringify(file)), [conn('fconn_x', 'orders api', 'http'), conn('fconn_y', 'Shop', 'http')]);
    expect(back.nodes[0].config).toEqual({ connection: 'fconn_x', path: '/orders/{{msg.payload.id}}' });
    expect(back.nodes[1].config.connection).toBe('fconn_b');
    expect(missing).toEqual([{ ref: 'fconn_b', name: 'Shop', type: 'postgres', exported: file.connections[1], nodes: ['pg_1'] }]);

    // Chosen for the import: the missing one becomes the local connection picked or created
    const chosen = importFlow(file, [conn('fconn_x', 'orders api', 'http'), conn('fconn_z', 'Produção', 'postgres')], { fconn_b: 'fconn_z' });
    expect(chosen.missing).toEqual([]);
    expect(chosen.draft.nodes[1].config.connection).toBe('fconn_z');
    expect({ ...back, nodes: [] }).toEqual({ ...withConn, nodes: [] });

    // The same server keeps the ids
    expect(importFlow(file, [conn('fconn_a', 'Orders API', 'http'), conn('fconn_b', 'Shop', 'postgres')]).draft).toEqual(withConn);
  });

  it('exports what recreates a connection, never its secret', () => {
    const pg = { id: 'fconn_pg', name: 'Loja', type: 'postgres', secret_set: true, http: null,
      postgres: { host: 'db.shop.test', port: 6543, database: 'loja', username: 'leitor', ssl_mode: 'require', provider: 'supabase', transaction_pooler: true, secret_set: true },
    } as unknown as FlowConnection;
    const api = { id: 'fconn_api', name: 'Orders', type: 'http', secret_set: true, postgres: null,
      http: { base_url: 'https://api.shop.test', auth: { type: 'header', username: null, header_name: 'X-Api-Key', secret_set: true }, headers: { Accept: 'application/json' } },
    } as unknown as FlowConnection;
    const used: FlowDraft = { ...draft, nodes: [
      { id: 'pg_1', type: 'postgres', config: { connection: 'fconn_pg', sql: 'select 1' } },
      { id: 'http_1', type: 'http-request', config: { connection: 'fconn_api', path: '/x' } },
    ] };
    const file = exportFlow(used, [pg, api]);
    expect(file.connections).toEqual([
      { id: 'fconn_pg', name: 'Loja', type: 'postgres',
        postgres: { host: 'db.shop.test', port: 6543, database: 'loja', username: 'leitor', ssl_mode: 'require', provider: 'supabase', transaction_pooler: true } },
      { id: 'fconn_api', name: 'Orders', type: 'http',
        http: { base_url: 'https://api.shop.test', auth: { type: 'header', username: null, header_name: 'X-Api-Key' }, headers: { Accept: 'application/json' } } },
    ]);
    expect(JSON.stringify(file)).not.toMatch(/secret|password/);

    // A file of before names only id, name and type; two nodes on the same connection make one entry
    const old = { format: 'agent-server.flow', version: 1, flow: { ...used, nodes: [used.nodes[0], { ...used.nodes[0], id: 'pg_2' }] },
      connections: [{ id: 'fconn_pg', name: 'Loja', type: 'postgres' }] };
    expect(importFlow(old, []).missing).toEqual([{ ref: 'fconn_pg', name: 'Loja', type: 'postgres',
      exported: { id: 'fconn_pg', name: 'Loja', type: 'postgres' }, nodes: ['pg_1', 'pg_2'] }]);
  });

  it('imports the body of POST /flows, and refuses what is not a flow', () => {
    expect(importFlow({ trigger: { name: 't' }, nodes: [], edges: [] }, []).draft)
      .toEqual({ name: null, trigger: { name: 't', description: '', parameters: { type: 'object', properties: {} }, position: null }, nodes: [], edges: [] });
    expect(() => importFlow([], [])).toThrow('trigger.name is missing');
    expect(() => importFlow({ format: 'n8n' }, [])).toThrow('Unknown format "n8n"');
    expect(() => importFlow({ trigger: { name: 't' }, nodes: {} }, [])).toThrow('nodes and edges must be lists');
    expect(() => importFlow('x', [])).toThrow('expected a JSON object');
  });
});

describe('fields of msg', () => {
  const fields = msgFieldsOf(toCanvas(draft).nodes);

  it('finds an expression on a field nothing writes, such as a misspelled payload', () => {
    expect(unknownExpressions({ params: { name: '{{msg.playload.name}}' } }, fields)).toEqual(['{{msg.playload.name}}']);
    expect(unknownExpressions({ params: { name: '{{msg.payload.name}}', all: '{{msg}}', env: '{{env.STORE}}' } }, fields)).toEqual([]);
    expect(unknownExpressions({ operations: [{ value: { text: 'a {{ msg.eror.message }} b {{msg.rowCount}}' } }] }, fields)).toEqual(['{{ msg.eror.message }}']);
  });

  it('accepts a field written by a Set node', () => {
    const set = { id: 'set_1', type: 'set' as const, config: { operations: [{ op: 'set', path: 'msg.order.id', value: 1 }, { op: 'delete', path: 'msg.gone' }] } };
    const own = msgFieldsOf(toCanvas({ ...draft, nodes: [set], edges: [] }).nodes);
    expect(unknownExpressions('{{msg.order.id}} {{msg.gone}}', own)).toEqual(['{{msg.gone}}']);
  });

  it('fills a new SQL parameter from the argument of the same name', () => {
    expect(parameterValue('id')).toBe('{{msg.payload.id}}');
    expect(parameterValue('other')).toBe('{{msg.payload.other}}');
    expect(parameterValue('')).toBe('');
    expect(expressionOptions(draft.trigger, { payload: { status: 'pago', cliente: { id: 7 } }, rowCount: 2, rows: [1] }))
      .toEqual(['{{msg.payload.id}}', '{{msg.payload.status}}', '{{msg.payload.cliente.id}}', '{{msg.rowCount}}', '{{msg.rows}}']);
  });
});
