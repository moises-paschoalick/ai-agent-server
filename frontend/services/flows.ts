import type { Edge, Node } from '@xyflow/react';
import type { FlowAuthType, FlowConnection, FlowPgProvider, FlowSslMode, FlowDraft, FlowGraphEdge, FlowNodeType, FlowStep, FlowTrigger, FlowView } from '../types';
import type { Tone } from './flow';

/** Id of the Tool trigger, as the API names it in the edges. */
export const TRIGGER_ID = 'trigger';
export const ERROR_PORT = 'error';

export const NODE_TYPES: { type: FlowNodeType; label: string; hint: string }[] = [
  { type: 'http-request', label: 'HTTP request', hint: 'Calls a REST API' },
  { type: 'postgres', label: 'Postgres', hint: 'Runs a SQL query' },
  { type: 'switch', label: 'Switch', hint: 'Sends msg by rules' },
  { type: 'set', label: 'Set', hint: 'Changes fields of msg' },
  { type: 'tool-output', label: 'Tool (output)', hint: 'Ends the flow: what the model receives' },
];

export const labelOf = (type: string) => NODE_TYPES.find((t) => t.type === type)?.label ?? type;

/** Config of a node just dropped on the canvas. */
export function defaultConfig(type: FlowNodeType): Record<string, any> {
  switch (type) {
    case 'http-request':
      return { method: 'GET', url: '' };
    case 'postgres':
      return { connection: '', sql: '', params: {}, read_only: true };
    case 'switch':
      return { property: 'msg.statusCode', mode: 'first', rules: [{ op: 'eq', value: 200 }, { op: 'else' }] };
    case 'set':
      return { operations: [{ op: 'set', path: 'msg.payload', value: '' }] };
    case 'tool-output':
      return { path: 'msg.payload' };
  }
}

/** Outputs of a node, as the engine counts them: a Switch has one per rule. */
export function outputCount(type: string, config: Record<string, any> | undefined): number {
  if (type === 'tool-output') return 0;
  if (type === 'switch') return Array.isArray(config?.rules) ? config!.rules.length : 0;
  return 1;
}

export const supportsErrorPort = (type: string) => type !== 'tool-output';

export interface TriggerData extends Record<string, unknown> {
  trigger: FlowTrigger;
  state?: StepState | null;
}

export interface FlowNodeData extends Record<string, unknown> {
  nodeType: FlowNodeType;
  config: Record<string, any>;
  errorPort: boolean;
  state?: StepState | null;
  /** The backend refused the draft citing this node. */
  invalid?: boolean;
}

export type TriggerNode = Node<TriggerData, 'trigger'>;
export type FlowNode = Node<FlowNodeData, 'flow'>;
export type EditorNode = TriggerNode | FlowNode;

const GAP = 300;

const edgeId = (source: string, port: string, target: string) => `${source}:${port}->${target}`;

export function toEdge(e: FlowGraphEdge): Edge {
  const port = e.source_port ?? '0';
  return { id: edgeId(e.source, port, e.target), source: e.source, sourceHandle: port, target: e.target };
}

/** The draft of the API as nodes and edges of the canvas; a node without a position goes to the right of the previous. */
export function toCanvas(draft: Pick<FlowDraft, 'trigger' | 'nodes' | 'edges'>): { nodes: EditorNode[]; edges: Edge[] } {
  const trigger: TriggerNode = {
    id: TRIGGER_ID,
    type: 'trigger',
    position: draft.trigger.position ?? { x: 0, y: 0 },
    deletable: false,
    data: { trigger: { ...draft.trigger, position: undefined } },
  };
  const nodes: FlowNode[] = draft.nodes.map((n, i) => ({
    id: n.id,
    type: 'flow',
    position: n.position ?? { x: (i + 1) * GAP, y: 0 },
    data: { nodeType: n.type, config: n.config ?? {}, errorPort: !!n.error_port },
  }));
  return { nodes: [trigger, ...nodes], edges: draft.edges.map(toEdge) };
}

const round = (p: { x: number; y: number }) => ({ x: Math.round(p.x), y: Math.round(p.y) });

/** The canvas as the body of PUT /flows: the trigger comes from its node, the ports from the handles. */
export function toDraft(name: string | null, nodes: EditorNode[], edges: Edge[]): FlowDraft {
  const triggerNode = nodes.find((n): n is TriggerNode => n.type === 'trigger');
  if (!triggerNode) throw new Error('The flow has no Tool trigger.');
  const { trigger } = triggerNode.data;
  return {
    name,
    trigger: { name: trigger.name, description: trigger.description, parameters: trigger.parameters, position: round(triggerNode.position) },
    nodes: nodes
      .filter((n): n is FlowNode => n.type === 'flow')
      .map((n) => ({
        id: n.id,
        type: n.data.nodeType,
        config: n.data.config,
        ...(n.data.errorPort ? { error_port: true } : {}),
        position: round(n.position),
      })),
    edges: edges.map((e) => ({ source: e.source, source_port: e.sourceHandle ?? '0', target: e.target })),
  };
}

/** `http_1`, `http_2`...: the first free id for a new node of this type. */
export function newNodeId(type: FlowNodeType, nodes: { id: string }[]): string {
  const prefix = type === 'http-request' ? 'http' : type === 'tool-output' ? 'output' : type;
  for (let i = 1; ; i++) {
    const id = `${prefix}_${i}`;
    if (!nodes.some((n) => n.id === id)) return id;
  }
}

/** A connection is only from an output (or the trigger) to a node that takes input, never to the trigger or itself. */
export function canConnect(c: { source: string | null; target: string | null }): boolean {
  return !!c.source && !!c.target && c.target !== TRIGGER_ID && c.source !== c.target;
}

/** The edges after rule `index` of Switch `nodeId` is removed: its edges go, and those of the later rules move up one port. */
export function withoutRule(edges: Edge[], nodeId: string, index: number): Edge[] {
  return edges.flatMap((e) => {
    if (e.source !== nodeId || e.sourceHandle === ERROR_PORT) return [e];
    const port = Number(e.sourceHandle ?? '0');
    if (port === index) return [];
    if (port < index) return [e];
    return [toEdge({ source: e.source, source_port: String(port - 1), target: e.target })];
  });
}

/** Edges whose output no longer exists: a port past the outputs of the node, or an error port turned off. */
export function danglingEdges(edges: Edge[], nodes: EditorNode[]): Edge[] {
  return edges.filter((e) => {
    const node = nodes.find((n) => n.id === e.source);
    if (!node || !nodes.some((n) => n.id === e.target)) return true;
    if (node.type === 'trigger') return (e.sourceHandle ?? '0') !== '0';
    const data = node.data as FlowNodeData;
    if (e.sourceHandle === ERROR_PORT) return !data.errorPort;
    return Number(e.sourceHandle ?? '0') >= outputCount(data.nodeType, data.config);
  });
}

/** Id of the node cited by a validation message of the backend ("Node 'http_1' (http-request): ..."). */
export function citedNode(message: string): string | null {
  const m = /(?:Node|Edge) '([^']+)'/.exec(message);
  return m ? m[1] : null;
}

// --- Fields of msg ---

/** The fields of msg the engine writes: the arguments and results, the HTTP and Postgres details, and a failure. */
const MSG_FIELDS = ['payload', 'statusCode', 'headers', 'rowCount', 'truncated', 'error'];

/** The fields msg can have in this flow: the engine's, and the ones a Set node writes. */
export function msgFieldsOf(nodes: EditorNode[]): string[] {
  const fields = new Set(MSG_FIELDS);
  for (const n of nodes) {
    if (n.type !== 'flow') continue;
    const { nodeType, config } = n.data as FlowNodeData;
    if (nodeType !== 'set' || !Array.isArray(config.operations)) continue;
    for (const o of config.operations) {
      const m = o?.op === 'set' ? /^\s*msg\.([\w$-]+)/.exec(String(o.path ?? '')) : null;
      if (m) fields.add(m[1]);
    }
  }
  return [...fields];
}

/**
 * The {{msg.field...}} of a config whose field nothing in the flow writes, such as a misspelled {{msg.playload.id}}:
 * the engine reads them as empty, without an error.
 */
export function unknownExpressions(config: unknown, fields: string[]): string[] {
  const found = new Set<string>();
  const walk = (value: unknown) => {
    if (typeof value === 'string') {
      for (const m of value.matchAll(/\{\{\s*msg\.([\w$-]+).*?\}\}/g)) if (!fields.includes(m[1])) found.add(m[0]);
    } else if (value && typeof value === 'object') Object.values(value).forEach(walk);
  };
  walk(config);
  return [...found];
}

/** The value a new SQL parameter comes with: the tool argument of the same name, when there is one. */
export function parameterValue(name: string): string {
  return /^[\w$-]+$/.test(name) ? `{{msg.payload.${name}}}` : '';
}

/**
 * The values a parameter can take from msg: the arguments of the tool, and the fields of the msg that reached the node
 * in the execution shown (objects opened up to 3 levels; an array is offered whole).
 */
export function expressionOptions(trigger: Pick<FlowTrigger, 'parameters'> | null | undefined, input: unknown): string[] {
  const found = new Set<string>();
  for (const name of Object.keys(trigger?.parameters?.properties ?? {})) found.add(`{{msg.payload.${name}}}`);
  const walk = (value: unknown, path: string, depth: number) => {
    if (value && typeof value === 'object' && !Array.isArray(value) && depth < 4) {
      for (const [k, v] of Object.entries(value)) if (/^[\w$-]+$/.test(k)) walk(v, `${path}.${k}`, depth + 1);
    } else if (depth > 1) {
      found.add(`{{${path}}}`);
    }
  };
  walk(input, 'msg', 1);
  return [...found].slice(0, 100);
}

// --- Arguments of the tool: list <-> JSON Schema ---

export type ArgType = 'string' | 'number' | 'integer' | 'boolean' | 'object' | 'array';
export const ARG_TYPES: ArgType[] = ['string', 'number', 'integer', 'boolean', 'object', 'array'];

export interface ToolArgument {
  name: string;
  type: ArgType;
  description: string;
  required: boolean;
}

/** The arguments of a schema; `editable` is false when the schema has more than the list can show (nested types, enums...). */
export function argumentsOf(schema: Record<string, any> | null | undefined): { args: ToolArgument[]; editable: boolean } {
  const properties: Record<string, any> = schema?.properties ?? {};
  const required: string[] = Array.isArray(schema?.required) ? schema!.required : [];
  let editable = !schema || ((schema.type === undefined || schema.type === 'object')
    && Object.keys(schema).every((k) => ['type', 'properties', 'required', 'additionalProperties'].includes(k)));
  const args = Object.entries(properties).map(([name, p]) => {
    const type = ARG_TYPES.includes(p?.type) ? p.type : 'string';
    if (!p || typeof p !== 'object' || p.type !== type || Object.keys(p).some((k) => k !== 'type' && k !== 'description')) editable = false;
    return { name, type, description: p?.description ?? '', required: required.includes(name) };
  });
  return { args, editable };
}

/** The schema of a list of arguments; each property keeps what `base` had for it that the list does not show. */
export function schemaOf(args: ToolArgument[], base: Record<string, any> | null = null): Record<string, any> {
  const properties: Record<string, any> = {};
  for (const a of args) {
    if (!a.name.trim()) continue;
    const before = base?.properties?.[a.name] ?? {};
    properties[a.name.trim()] = { ...before, type: a.type, ...(a.description.trim() ? { description: a.description.trim() } : {}) };
    if (!a.description.trim()) delete properties[a.name.trim()].description;
  }
  const required = args.filter((a) => a.required && a.name.trim()).map((a) => a.name.trim());
  return { type: 'object', properties, ...(required.length ? { required } : {}) };
}

/** Initial values of the Test form: the last arguments used, or an empty value of each type. */
export function testArguments(schema: Record<string, any>, last: Record<string, any> | null): Record<string, any> {
  const out: Record<string, any> = {};
  for (const [name, p] of Object.entries<any>(schema?.properties ?? {})) {
    if (last && name in last) out[name] = last[name];
    else out[name] = p?.type === 'boolean' ? false : p?.type === 'object' ? {} : p?.type === 'array' ? [] : p?.type === 'number' || p?.type === 'integer' ? null : '';
  }
  return out;
}

// --- Executions on the canvas ---

export interface StepState {
  tone: Tone;
  port: string | null;
  input: any;
  output: any;
  error: string | null;
  durationMs: number;
}

/** State of each node in an execution: `ok`, or `error` when it failed; a node not reached is not in the map. */
export function stepStates(steps: FlowStep[]): Record<string, StepState> {
  const states: Record<string, StepState> = {};
  for (const s of steps) {
    states[s.node_id] = {
      tone: s.error ? 'error' : 'ok',
      port: s.port,
      input: s.input,
      output: s.output,
      error: s.error,
      durationMs: s.duration_ms,
    };
  }
  return states;
}

/** Ids of the edges the execution went through: the source left by that port and the target ran. */
export function travelledEdges(steps: FlowStep[], edges: Edge[]): Set<string> {
  const left = new Set(steps.filter((s) => s.port !== null).map((s) => `${s.node_id}:${s.port}`));
  const ran = new Set(steps.map((s) => s.node_id));
  return new Set(edges.filter((e) => left.has(`${e.source}:${e.sourceHandle ?? '0'}`) && ran.has(e.target)).map((e) => e.id));
}

// --- The flows of an assistant ---

export type FlowState = 'published' | 'draft changes' | 'not published';

export function flowState(f: Pick<FlowView, 'status' | 'draft_changed'>): FlowState {
  if (f.status !== 'published') return 'not published';
  return f.draft_changed ? 'draft changes' : 'published';
}

/** Names of the functions an assistant declares (its `tools` in the OpenAI format). */
export function declaredNames(tools: any[] | null | undefined): string[] {
  return (tools ?? []).filter((t) => t?.type === 'function' && t.function?.name).map((t) => t.function.name as string);
}

/** Flows whose tool the assistant declares: by the declared name, the published name, or the trigger of the draft. */
export function flowsOf(flows: FlowView[], declared: string[]): FlowView[] {
  return flows.filter((f) => declared.includes(f.declared_name ?? '') || declared.includes(f.tool_name ?? '') || declared.includes(f.trigger.name));
}

export type FlowToolState = 'published' | 'not published';

/** A function of an assistant that declares a flow: the flow's state, and the flow to open in the editor. */
export interface FlowToolInfo {
  state: FlowToolState;
  flowId: string;
}

/**
 * The names a function of an assistant can declare a flow by, with the flow's state; a published flow wins over a
 * draft with the same name (as on the server). The assistant cannot edit these: the flow decides its tool.
 */
export function flowToolStates(flows: FlowView[]): Record<string, FlowToolInfo> {
  const states: Record<string, FlowToolInfo> = {};
  for (const f of flows) {
    const name = f.tool_name ?? f.declared_name ?? f.trigger.name;
    if (!name) continue;
    if (f.tool_name) states[name] = { state: 'published', flowId: f.id };
    else if (!states[name]) states[name] = { state: 'not published', flowId: f.id };
  }
  return states;
}

/** What the Run node shows: the published flows the assistant declares. */
export function publishedCount(flows: FlowView[], declared: string[]): number {
  return flows.filter((f) => f.status === 'published' && f.tool_name && declared.includes(f.tool_name)).length;
}

/**
 * The tools of the assistant declaring the flow by name, or null when it is already declared. The server writes the
 * flow's description and arguments in it: the flow decides its tool.
 */
export function withFunction(tools: any[], name: string): any[] | null {
  if (!name || declaredNames(tools).includes(name)) return null;
  return [...tools, { type: 'function', function: { name } }];
}

/** The tools of the assistant without that function. */
export function withoutFunction(tools: any[], name: string): any[] {
  return tools.filter((t) => !(t?.type === 'function' && t.function?.name === name));
}

/** A new flow: the trigger, and a Tool output after it. */
export function newDraft(name: string): FlowDraft {
  return {
    name: null,
    trigger: { name, description: '', parameters: { type: 'object', properties: {} }, position: { x: 0, y: 0 } },
    nodes: [{ id: 'output_1', type: 'tool-output', config: { path: 'msg.payload' }, position: { x: GAP, y: 0 } }],
    edges: [{ source: TRIGGER_ID, source_port: '0', target: 'output_1' }],
  };
}

// --- Values typed in a field ---

/** What a value field holds: a number, true, false, null or JSON keep their type; anything else is text ({{expressions}} included). */
export function looseValue(text: string): any {
  const t = text.trim();
  if (t === '') return '';
  if (/^(-?\d|true$|false$|null$|\[|\{)/.test(t)) {
    try {
      return JSON.parse(t);
    } catch {
      return text;
    }
  }
  if (t.startsWith('"')) {
    try {
      return JSON.parse(t);
    } catch {
      return text;
    }
  }
  return text;
}

/** The text of a value in its field: inverse of looseValue (a text that would read as another type goes quoted). */
export function looseText(value: any): string {
  if (value === undefined) return '';
  if (typeof value === 'string') return typeof looseValue(value) === 'string' && looseValue(value) === value ? value : JSON.stringify(value);
  return JSON.stringify(value);
}

// --- Debug: what each node sent on ---

export interface DebugEntry {
  /** Position in the execution, from 1. */
  index: number;
  nodeId: string;
  nodeType: string;
  port: string | null;
  durationMs: number;
  error: string | null;
  /** The msg.payload that left the node; for a Tool output, the result the model receives. */
  payload: any;
  /** Everything that left the node (msg, or the result). */
  output: any;
  /** The step was cut for the record (over 64 KB): `output` holds its preview text. */
  truncated: boolean;
}

/**
 * The debug entries of an execution, in the order the nodes ran: only the nodes with debug on, or every node when
 * none is on. A node that failed shows the payload it received.
 */
export function debugEntries(steps: FlowStep[], debugIds: Set<string>): DebugEntry[] {
  const all = debugIds.size === 0;
  return steps.flatMap((s, i) => {
    if (!all && !debugIds.has(s.node_id)) return [];
    const truncated = !!s.output && typeof s.output === 'object' && s.output.truncated === true && 'preview' in s.output;
    const isResult = s.node_type === 'tool-output';
    const source = s.output ?? s.input;
    const payload = truncated ? s.output.preview : isResult ? s.output : source && typeof source === 'object' && 'payload' in source ? source.payload : undefined;
    return [{
      index: i + 1,
      nodeId: s.node_id,
      nodeType: s.node_type,
      port: s.port ?? null,
      durationMs: s.duration_ms,
      error: s.error ?? null,
      payload,
      output: s.output ?? null,
      truncated,
    }];
  });
}

// --- Export and import ---

export const EXPORT_FORMAT = 'agent-server.flow';

/**
 * A connection in a file: what recreates it, never a secret (password, token or the value of the auth header).
 * Files exported before have only id, name and type.
 */
export interface ExportedConnection {
  id: string;
  name: string;
  type: 'http' | 'postgres';
  postgres?: { host: string; port: number; database: string; username: string; ssl_mode: FlowSslMode; provider: FlowPgProvider; transaction_pooler: boolean };
  http?: { base_url: string; auth: { type: FlowAuthType; username: string | null; header_name: string | null }; headers: Record<string, string> };
}

/** A flow as a file: the draft, and the connections it names. */
export interface FlowExport {
  format: typeof EXPORT_FORMAT;
  version: 1;
  exported_at: string;
  flow: FlowDraft;
  connections: ExportedConnection[];
}

/** A connection of the file that does not exist here: chosen or created before the import (design D8). */
export interface MissingConnection {
  /** The id in the file, which the nodes cite. */
  ref: string;
  name: string;
  type: 'http' | 'postgres';
  /** What the file says about it; null in a file that names only the id. */
  exported: ExportedConnection | null;
  /** Nodes that use it. */
  nodes: string[];
}

function exported(c: FlowConnection): ExportedConnection {
  const out: ExportedConnection = { id: c.id, name: c.name, type: c.type };
  if (c.type === 'postgres' && c.postgres) {
    const p = c.postgres;
    out.postgres = { host: p.host, port: p.port, database: p.database, username: p.username, ssl_mode: p.ssl_mode, provider: p.provider,
      transaction_pooler: p.transaction_pooler };
  }
  if (c.type === 'http' && c.http) {
    const h = c.http;
    out.http = { base_url: h.base_url, auth: { type: h.auth.type, username: h.auth.username, header_name: h.auth.header_name }, headers: { ...h.headers } };
  }
  return out;
}

const connectionKind = (type: string) => (type === 'postgres' ? 'postgres' : type === 'http-request' ? 'http' : null);

export function exportFlow(draft: FlowDraft, connections: FlowConnection[], now = new Date()): FlowExport {
  const used = new Set(draft.nodes.map((n) => n.config?.connection).filter(Boolean));
  return {
    format: EXPORT_FORMAT,
    version: 1,
    exported_at: now.toISOString(),
    flow: draft,
    connections: connections.filter((c) => used.has(c.id)).map(exported),
  };
}

/** File name of an export: the tool name, safe for any system. */
export const exportFileName = (draft: FlowDraft) => `${(draft.trigger.name || 'flow').replace(/[^A-Za-z0-9_-]/g, '_')}.flow.json`;

/**
 * The draft in a file: an export of this editor, or the body of POST /flows. The connection of each node becomes the
 * one `chosen` for its id in the file, or else the local one with the same name and type (or the same id). `missing`
 * lists the connections that do not exist here: the server refuses a flow that names one, so they are chosen or
 * created first, and the import is made again with `chosen`.
 */
export function importFlow(data: unknown, connections: FlowConnection[], chosen: Record<string, string> = {}): { draft: FlowDraft; missing: MissingConnection[] } {
  if (!data || typeof data !== 'object') throw new Error('The file is not a flow: expected a JSON object.');
  const root = data as any;
  if (root.format !== undefined && root.format !== EXPORT_FORMAT) throw new Error(`Unknown format "${root.format}".`);
  const flow = root.format === EXPORT_FORMAT ? root.flow : root;
  if (!flow || typeof flow !== 'object' || !flow.trigger || typeof flow.trigger.name !== 'string') {
    throw new Error('The file is not a flow: trigger.name is missing.');
  }
  if (!Array.isArray(flow.nodes) || !Array.isArray(flow.edges)) throw new Error('The file is not a flow: nodes and edges must be lists.');
  const named: ExportedConnection[] = Array.isArray(root.connections) ? root.connections : [];
  const missing: MissingConnection[] = [];
  const nodes = flow.nodes.map((n: any) => {
    const kind = connectionKind(n?.type);
    const ref = n?.config?.connection;
    if (!kind || !ref) return n;
    const file = named.find((c) => c.id === ref) ?? null;
    const local = connections.find((c) => c.type === kind && c.id === chosen[ref])
      ?? (file && connections.find((c) => c.type === kind && c.name.toLowerCase() === file.name.toLowerCase()))
      ?? connections.find((c) => c.type === kind && c.id === ref);
    if (local) return { ...n, config: { ...n.config, connection: local.id } };
    const known = missing.find((m) => m.ref === ref);
    if (known) known.nodes.push(n.id);
    else missing.push({ ref, name: file?.name ?? ref, type: kind, exported: file && file.type === kind ? file : null, nodes: [n.id] });
    return n;
  });
  return {
    draft: {
      name: typeof flow.name === 'string' ? flow.name : null,
      trigger: {
        name: flow.trigger.name,
        description: flow.trigger.description ?? '',
        parameters: flow.trigger.parameters ?? { type: 'object', properties: {} },
        position: flow.trigger.position ?? null,
      },
      nodes,
      edges: flow.edges,
    },
    missing,
  };
}
