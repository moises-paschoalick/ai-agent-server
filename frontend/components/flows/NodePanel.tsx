import React, { useEffect, useState } from 'react';
import { AlertTriangle, ChevronRight, Plus, Table2, Trash2 } from 'lucide-react';
import SqlRun from './SqlRun';
import JsonEditor from '../JsonEditor';
import type { FlowConnection, FlowTrigger } from '../../types';
import {
  ARG_TYPES, ArgType, EditorNode, FlowNode, StepState, ToolArgument, TriggerNode, argumentsOf, expressionOptions, labelOf, msgFieldsOf, parameterValue, schemaOf,
  supportsErrorPort, unknownExpressions,
} from '../../services/flows';
import { firstTableOf, sqlParameterNames } from '../../services/databases';
import ConnectionField from './ConnectionField';
import { EXPRESSION_HINT, Field, JsonView, KeyValueEditor, VALUE_HINT, ValueInput, iconButton, input, inputBase, mono, monoBase } from './ui';

// --- Tool trigger ---

/** The arguments as a list, and the full JSON Schema; each edits the other. */
export const ToolArguments: React.FC<{ value: Record<string, any>; onChange: (schema: Record<string, any>) => void }> = ({ value, onChange }) => {
  const [text, setText] = useState(() => JSON.stringify(value, null, 2));
  // The JSON follows the list, but not while it holds what is being typed
  useEffect(() => {
    try {
      if (JSON.stringify(JSON.parse(text)) === JSON.stringify(value)) return;
    } catch {
      // being typed
    }
    setText(JSON.stringify(value, null, 2));
  }, [value]);

  const { editable } = argumentsOf(value);
  // The rows are kept here: a new one has no name yet, and the schema has no place for it
  const [args, setRows] = useState<ToolArgument[]>(() => argumentsOf(value).args);
  useEffect(() => {
    if (JSON.stringify(schemaOf(args, value)) !== JSON.stringify(value)) setRows(argumentsOf(value).args);
  }, [value]);
  const setArgs = (list: ToolArgument[]) => {
    setRows(list);
    onChange(schemaOf(list, value));
  };
  const patch = (i: number, p: Partial<ToolArgument>) => setArgs(args.map((a, j) => (j === i ? { ...a, ...p } : a)));

  return (
    <div className="space-y-2">
      <span className="block text-[11px] font-semibold text-gray-400 uppercase tracking-wider">Arguments</span>
      {!editable && <p className="text-xs text-amber-400">This schema has more than the list shows: edit it in the JSON below.</p>}
      {args.map((a, i) => (
        <div key={i} className="p-2 rounded-md border border-[#2d2d2d] bg-[#181818] space-y-1.5">
          <div className="flex gap-1.5">
            <input className={`${monoBase} flex-1 min-w-0`} value={a.name} placeholder="name" aria-label="Argument name" disabled={!editable}
                   onChange={(e) => patch(i, { name: e.target.value.replace(/[^A-Za-z0-9_-]/g, '') })} />
            <select className={`${inputBase} w-28 shrink-0`} value={a.type} aria-label="Argument type" disabled={!editable} onChange={(e) => patch(i, { type: e.target.value as ArgType })}>
              {ARG_TYPES.map((t) => <option key={t} value={t}>{t}</option>)}
            </select>
            <button type="button" className={iconButton} aria-label={`Remove argument ${a.name}`} disabled={!editable} onClick={() => setArgs(args.filter((_, j) => j !== i))}>
              <Trash2 className="w-3.5 h-3.5" />
            </button>
          </div>
          <input className={input} value={a.description} placeholder="What the model must put here" aria-label="Argument description" disabled={!editable}
                 onChange={(e) => patch(i, { description: e.target.value })} />
          <label className="flex items-center gap-2 text-xs text-gray-300">
            <input type="checkbox" className="accent-emerald-500" checked={a.required} disabled={!editable} onChange={(e) => patch(i, { required: e.target.checked })} />
            Required
          </label>
        </div>
      ))}
      <button
        type="button"
        className="inline-flex items-center gap-1 text-xs text-emerald-400 hover:text-emerald-300 disabled:opacity-50"
        disabled={!editable || args.some((a) => !a.name)}
        onClick={() => setArgs([...args, { name: '', type: 'string', description: '', required: false }])}
      >
        <Plus className="w-3.5 h-3.5" />Add argument
      </button>
      <Field label="JSON Schema" hint="The parameters of the function, as in POST /tools.">
        <JsonEditor
          value={text}
          height="h-48"
          onChange={(t) => {
            setText(t);
            try {
              const parsed = JSON.parse(t);
              if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) onChange(parsed);
            } catch {
              // shown by the editor
            }
          }}
        />
      </Field>
    </div>
  );
};

const TriggerPanel: React.FC<{ trigger: FlowTrigger; onChange: (t: FlowTrigger) => void; nameTaken?: boolean }> = ({ trigger, onChange, nameTaken }) => (
  <div className="space-y-3">
    <Field label="Tool name" hint="The name of the function the model calls. Letters, digits, _ and -.">
      <input className={`${mono} ${nameTaken ? 'border-red-500 focus:ring-red-500' : ''}`} value={trigger.name} maxLength={64} aria-invalid={nameTaken}
             onChange={(e) => onChange({ ...trigger, name: e.target.value.replace(/[^A-Za-z0-9_-]/g, '') })} />
      {nameTaken && <p role="alert" className="mt-1 text-xs text-red-400">Another flow already uses this name. Each tool needs its own name.</p>}
    </Field>
    <Field label="Description" hint="When the model should call it, and what it returns.">
      <textarea className={input} rows={3} value={trigger.description} onChange={(e) => onChange({ ...trigger, description: e.target.value })} />
    </Field>
    <ToolArguments value={trigger.parameters ?? { type: 'object', properties: {} }} onChange={(parameters) => onChange({ ...trigger, parameters })} />
    <p className="text-xs text-gray-500">The arguments the model sends arrive in msg.payload.</p>
  </div>
);

// --- Nodes ---

type Config = Record<string, any>;
interface ConfigProps {
  onViewTables?: (connectionId: string, table?: { schema: string; table: string } | null) => void;
  config: Config;
  set: (patch: Config) => void;
  connections: FlowConnection[];
  onConnectionSaved: (c: FlowConnection) => void;
}

const HttpPanel: React.FC<ConfigProps> = ({ config, set, connections, onConnectionSaved }) => {
  const body = config.body;
  const [bodyText, setBodyText] = useState(() => (body === undefined ? '' : typeof body === 'string' ? body : JSON.stringify(body, null, 2)));
  const method = (config.method ?? 'GET').toUpperCase();
  return (
    <div className="space-y-3">
      <Field label="Method">
        <select className={input} value={method} onChange={(e) => set({ method: e.target.value })}>
          {['GET', 'POST', 'PUT', 'DELETE'].map((m) => <option key={m}>{m}</option>)}
        </select>
      </Field>
      <ConnectionField
        kind="http"
        optional
        value={config.connection ?? ''}
        connections={connections}
        onSaved={onConnectionSaved}
        testPath={config.path && !config.path.includes('{{') ? config.path : undefined}
        onChange={(id) => set(id ? { connection: id, url: undefined, path: config.path ?? '/' } : { connection: undefined, path: undefined, url: config.url ?? '' })}
      />
      {config.connection ? (
        <Field label="Path" hint={EXPRESSION_HINT}>
          <input className={mono} value={config.path ?? ''} placeholder="/orders/{{msg.payload.id}}" onChange={(e) => set({ path: e.target.value })} />
        </Field>
      ) : (
        <Field label="URL" hint={`${EXPRESSION_HINT} With a connection, its secret goes in the call and never in the flow.`}>
          <input className={mono} value={config.url ?? ''} placeholder="https://api.example.com/orders/{{msg.payload.id}}" onChange={(e) => set({ url: e.target.value })} />
        </Field>
      )}
      <Field label="Headers">
        <KeyValueEditor value={config.headers ?? {}} onChange={(headers) => set({ headers })} keyPlaceholder="Header" valuePlaceholder="Value or {{expression}}" addLabel="Add header" />
      </Field>
      {method !== 'GET' && method !== 'DELETE' && (
        <Field label="Body" hint="JSON is sent as application/json, and {{msg.payload}} alone keeps its type; anything else goes as text.">
          <textarea
            className={`${mono} text-xs`}
            rows={5}
            value={bodyText}
            spellCheck={false}
            onChange={(e) => {
              setBodyText(e.target.value);
              let value: any = e.target.value;
              try {
                const parsed = JSON.parse(e.target.value);
                if (parsed !== null && typeof parsed === 'object') value = parsed;
              } catch {
                // text
              }
              set({ body: e.target.value.trim() === '' ? undefined : value });
            }}
          />
        </Field>
      )}
      <Field label="Timeout (seconds)" hint="Empty uses AGENT_FLOWS_HTTP_TIMEOUT.">
        <input className={input} inputMode="numeric" value={config.timeout_seconds ?? ''}
               onChange={(e) => set({ timeout_seconds: e.target.value === '' ? undefined : Number(e.target.value) || e.target.value })} />
      </Field>
      <p className="text-xs text-gray-500">Gives msg.statusCode, msg.headers and msg.payload (JSON read, or the text). An answer 4xx or 5xx is not a failure: use a Switch on msg.statusCode.</p>
    </div>
  );
};

const PostgresPanel: React.FC<ConfigProps & { trigger: FlowTrigger | null; msgInput?: unknown }> = ({ config, set, connections, onConnectionSaved, onViewTables, trigger, msgInput }) => {
  const readOnly = config.read_only !== false;
  const connection = connections.find((c) => c.id === config.connection && c.type === 'postgres');
  const params = config.params ?? {};
  const nodeTable = firstTableOf(config.sql ?? '');
  const missing = sqlParameterNames(config.sql ?? '').filter((name) => !Object.hasOwn(params, name));
  return (
    <div className="space-y-3">
      <ConnectionField kind="postgres" value={config.connection ?? ''} connections={connections} onSaved={onConnectionSaved} onChange={(connection) => set({ connection })} />
      {onViewTables && (
        <button type="button"
                className="group w-full flex items-center gap-3 px-3 py-2.5 rounded-lg border border-violet-500/40 bg-violet-500/10 text-left hover:bg-violet-500/20 hover:border-violet-400 transition disabled:opacity-40 disabled:cursor-not-allowed disabled:hover:bg-violet-500/10"
                disabled={!connection} onClick={() => connection && onViewTables(connection.id, nodeTable)}
                title={connection ? 'Open the Databases tab with this connection; the flow stays as it is' : 'Choose a connection first'}>
          <span className="shrink-0 w-8 h-8 rounded-md bg-violet-500/20 flex items-center justify-center">
            <Table2 className="w-4 h-4 text-violet-300" />
          </span>
          <span className="flex-1 min-w-0">
            <span className="block text-sm font-medium text-violet-200">View tables</span>
            <span className="block text-xs text-gray-400 truncate">
              {!connection ? 'Choose a connection first' : nodeTable ? `Opens ${nodeTable.table} of ${connection.name}, read only` : `Columns and rows of ${connection.name}, read only`}
            </span>
          </span>
          <ChevronRight className="w-4 h-4 shrink-0 text-violet-300 transition-transform group-hover:translate-x-0.5" />
        </button>
      )}
      <Field label="SQL" hint="Use :name for each value, from the parameters below. {{ }} is not allowed here: it would let the model write SQL.">
        <textarea className={`${mono} text-xs leading-5`} rows={7} value={config.sql ?? ''} spellCheck={false}
                  placeholder="select status, total from orders where id = :id" onChange={(e) => set({ sql: e.target.value })} />
      </Field>
      <SqlRun connectionId={connection?.id ?? null} sql={config.sql ?? ''} params={config.params ?? {}} writes={!readOnly} />
      <Field label="Parameters" hint={EXPRESSION_HINT}>
        <KeyValueEditor value={config.params ?? {}} onChange={(params) => set({ params })} keyPlaceholder="name" valuePlaceholder="{{msg.payload.id}}" addLabel="Add parameter"
                        valueFor={parameterValue} options={expressionOptions(trigger, msgInput)} />
      </Field>
      {missing.length > 0 && (
        <div className="flex flex-wrap items-center gap-1.5 text-xs text-amber-400">
          <span>The SQL uses parameters that are not in the list:</span>
          {missing.map((name) => (
            <button key={name} type="button" className="px-1.5 py-0.5 rounded border border-amber-500/40 font-mono hover:bg-amber-500/10"
                    onClick={() => set({ params: { ...params, [name]: parameterValue(name) } })}>
              Add :{name}
            </button>
          ))}
        </div>
      )}
      <label className="flex items-start gap-2 text-sm text-gray-200">
        <input type="checkbox" className="mt-0.5 accent-emerald-500" checked={readOnly} onChange={(e) => set({ read_only: e.target.checked })} />
        <span>
          Read only
          <span className="block text-xs text-gray-500">The query runs in a read-only transaction.</span>
        </span>
      </label>
      {!readOnly && (
        <p className="flex gap-1.5 text-xs text-amber-400">
          <AlertTriangle className="w-3.5 h-3.5 shrink-0 mt-px" />
          The model decides when to call this tool and with which values. A write can run more than once if the run is tried again.
        </p>
      )}
      <p className="text-xs text-gray-500">Gives msg.payload with the rows, msg.rowCount, and msg.truncated when the rows passed AGENT_FLOWS_POSTGRES_MAX_ROWS.</p>
    </div>
  );
};

const OPS = ['eq', 'neq', 'lt', 'lte', 'gt', 'gte', 'between', 'in', 'contains', 'regex', 'isEmpty', 'isNotEmpty', 'isType', 'else'];
const NO_VALUE = ['isEmpty', 'isNotEmpty', 'else'];

const SwitchPanel: React.FC<ConfigProps & { onRemoveRule: (index: number) => void }> = ({ config, set, onRemoveRule }) => {
  const rules: any[] = config.rules ?? [];
  const setRule = (i: number, patch: Record<string, any>) => set({ rules: rules.map((r, j) => (j === i ? { ...r, ...patch } : r)) });
  return (
    <div className="space-y-3">
      <Field label="Property" hint="The value the rules look at.">
        <input className={mono} value={config.property ?? ''} placeholder="msg.statusCode" onChange={(e) => set({ property: e.target.value })} />
      </Field>
      <div>
        <span className="block text-[11px] font-semibold text-gray-400 uppercase tracking-wider mb-1">Rules · one output each</span>
        <div className="space-y-1.5">
          {rules.map((r, i) => (
            <div key={i} className="flex items-center gap-1.5">
              <span className="w-5 text-xs text-gray-500 font-mono text-right">{i}</span>
              <select className={`${inputBase} w-28 shrink-0`} aria-label={`Rule ${i} operator`} value={r.op} onChange={(e) => setRule(i, { op: e.target.value })}>
                {OPS.map((o) => <option key={o}>{o}</option>)}
              </select>
              {!NO_VALUE.includes(r.op) && (
                <div className="flex-1 min-w-0"><ValueInput value={r.value} label={`Rule ${i} value`} onChange={(value) => setRule(i, { value })} /></div>
              )}
              {r.op === 'between' && (
                <div className="flex-1 min-w-0"><ValueInput value={r.value2} label={`Rule ${i} second value`} onChange={(value2) => setRule(i, { value2 })} /></div>
              )}
              {NO_VALUE.includes(r.op) && <span className="flex-1" />}
              <button type="button" className={iconButton} aria-label={`Remove rule ${i}`} onClick={() => onRemoveRule(i)}><Trash2 className="w-3.5 h-3.5" /></button>
            </div>
          ))}
        </div>
        <button type="button" className="inline-flex items-center gap-1 mt-1.5 text-xs text-emerald-400 hover:text-emerald-300"
                onClick={() => {
                  // A new rule goes before an else, which must stay last
                  const elseAt = rules.findIndex((r) => r.op === 'else');
                  const rule = { op: 'eq', value: '' };
                  set({ rules: elseAt < 0 ? [...rules, rule] : [...rules.slice(0, elseAt), rule, ...rules.slice(elseAt)] });
                }}>
          <Plus className="w-3.5 h-3.5" />Add rule
        </button>
        <p className="text-xs text-gray-500 mt-1">{VALUE_HINT} "in" takes a JSON list; "isType" a type name, such as number.</p>
      </div>
      <Field label="Mode">
        <select className={input} value={config.mode ?? 'first'} onChange={(e) => set({ mode: e.target.value })}>
          <option value="first">Only the first rule that matches</option>
          <option value="all">Every rule that matches</option>
        </select>
      </Field>
    </div>
  );
};

const SetPanel: React.FC<ConfigProps> = ({ config, set }) => {
  const ops: any[] = config.operations ?? [];
  const setOp = (i: number, patch: Record<string, any>) => set({ operations: ops.map((o, j) => (j === i ? { ...o, ...patch } : o)) });
  return (
    <div className="space-y-2">
      <span className="block text-[11px] font-semibold text-gray-400 uppercase tracking-wider">Operations, in order</span>
      {ops.map((o, i) => (
        <div key={i} className="p-2 rounded-md border border-[#2d2d2d] bg-[#181818] space-y-1.5">
          <div className="flex gap-1.5">
            <select className={`${inputBase} w-24 shrink-0`} value={o.op} aria-label={`Operation ${i}`} onChange={(e) => setOp(i, { op: e.target.value, ...(e.target.value === 'delete' ? { value: undefined } : {}) })}>
              <option value="set">set</option>
              <option value="delete">delete</option>
            </select>
            <input className={`${monoBase} flex-1 min-w-0`} value={o.path ?? ''} placeholder="msg.payload.status" aria-label={`Path ${i}`} onChange={(e) => setOp(i, { path: e.target.value })} />
            <button type="button" className={iconButton} aria-label={`Remove operation ${i}`} onClick={() => set({ operations: ops.filter((_, j) => j !== i) })}>
              <Trash2 className="w-3.5 h-3.5" />
            </button>
          </div>
          {o.op === 'set' && <ValueInput value={o.value} label={`Value ${i}`} placeholder="value or {{msg.payload.id}}" onChange={(value) => setOp(i, { value })} />}
        </div>
      ))}
      <button type="button" className="inline-flex items-center gap-1 text-xs text-emerald-400 hover:text-emerald-300"
              onClick={() => set({ operations: [...ops, { op: 'set', path: 'msg.payload', value: '' }] })}>
        <Plus className="w-3.5 h-3.5" />Add operation
      </button>
      <p className="text-xs text-gray-500">{VALUE_HINT} {EXPRESSION_HINT}</p>
    </div>
  );
};

const OutputPanel: React.FC<ConfigProps> = ({ config, set }) => (
  <Field label="Result" hint="The value the model receives as the result of the tool, written as JSON. The first Tool (output) reached ends the flow.">
    <input className={mono} value={config.path ?? 'msg.payload'} onChange={(e) => set({ path: e.target.value })} />
  </Field>
);

// --- The panel ---

export interface NodePanelProps {
  node: TriggerNode | FlowNode;
  /** Every node of the flow, to know the arguments of the tool and the fields msg can have. */
  nodes: EditorNode[];
  state: StepState | null;
  connections: FlowConnection[];
  onConnectionSaved: (c: FlowConnection) => void;
  onTrigger: (t: FlowTrigger) => void;
  onConfig: (id: string, config: Config) => void;
  onErrorPort: (id: string, on: boolean) => void;
  onRemoveRule: (id: string, index: number) => void;
  onDelete: (id: string) => void;
  onViewTables?: (connectionId: string, table?: { schema: string; table: string } | null) => void;
  /** The tool name is used by another flow. */
  nameTaken?: boolean;
}

const NodePanel: React.FC<NodePanelProps> = ({ node, nodes, state, connections, onConnectionSaved, onTrigger, onConfig, onErrorPort, onRemoveRule, onDelete, onViewTables, nameTaken }) => {
  const header = (title: string, subtitle: string, deletable: boolean) => (
    <div className="flex items-center gap-2 mb-3">
      <div className="flex-1 min-w-0">
        <h3 className="text-sm font-semibold text-white">{title}</h3>
        <p className="text-xs text-gray-500 font-mono truncate">{subtitle}</p>
      </div>
      {deletable && (
        <button type="button" className={iconButton} onClick={() => onDelete(node.id)} aria-label={`Delete node ${node.id}`} title="Delete node (Delete)">
          <Trash2 className="w-4 h-4" />
        </button>
      )}
    </div>
  );

  const run = state && (
    <div className="mt-4 pt-3 border-t border-[#2d2d2d] space-y-2">
      <h4 className="text-xs font-semibold text-gray-300">In this execution · {state.durationMs} ms{state.port && state.port !== '0' ? ` · output ${state.port}` : ''}</h4>
      {state.error && <p className="text-xs text-red-300 whitespace-pre-wrap">{state.error}</p>}
      <JsonView label="Input (msg)" value={state.input} />
      <JsonView label="Output" value={state.output} />
    </div>
  );

  if (node.type === 'trigger') {
    return (
      <div>
        {header('Tool (input)', 'Starts the flow when the model calls the tool: its name, description and arguments', false)}
        <TriggerPanel trigger={node.data.trigger} onChange={onTrigger} nameTaken={nameTaken} />
        {run}
      </div>
    );
  }

  const { nodeType, config, errorPort } = node.data;
  const trigger = nodes.find((n): n is TriggerNode => n.type === 'trigger')?.data.trigger ?? null;
  const unknown = unknownExpressions(config, msgFieldsOf(nodes));
  const props: ConfigProps = { config, connections, onConnectionSaved, onViewTables, set: (patch) => onConfig(node.id, { ...config, ...patch }) };
  return (
    <div>
      {header(labelOf(nodeType), node.id, true)}
      {nodeType === 'http-request' && <HttpPanel key={node.id} {...props} />}
      {nodeType === 'postgres' && <PostgresPanel {...props} trigger={trigger} msgInput={state?.input} />}
      {nodeType === 'switch' && <SwitchPanel {...props} onRemoveRule={(i) => onRemoveRule(node.id, i)} />}
      {nodeType === 'set' && <SetPanel {...props} />}
      {nodeType === 'tool-output' && <OutputPanel {...props} />}
      {unknown.length > 0 && (
        <p role="alert" className="flex gap-1.5 mt-3 text-xs text-amber-400">
          <AlertTriangle className="w-3.5 h-3.5 shrink-0 mt-px" />
          <span>
            Nothing in this flow writes <span className="font-mono break-all">{unknown.join(', ')}</span>, so it will be empty. The arguments of the tool are in msg.payload.
          </span>
        </p>
      )}
      {supportsErrorPort(nodeType) && (
        <label className="flex items-start gap-2 mt-4 text-sm text-gray-200">
          <input type="checkbox" className="mt-0.5 accent-emerald-500" checked={errorPort} onChange={(e) => onErrorPort(node.id, e.target.checked)} />
          <span>
            Error output
            <span className="block text-xs text-gray-500">A failure goes out here with msg.error, instead of ending the flow with an error.</span>
          </span>
        </label>
      )}
      {run}
    </div>
  );
};

export default NodePanel;
