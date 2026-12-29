import React from 'react';
import { Plus, Trash2 } from 'lucide-react';
import { looseText, looseValue } from '../../services/flows';

/** Without a width, for fields that set their own. */
export const inputBase = 'bg-[#212121] border border-[#2d2d2d] rounded-md px-2.5 py-1.5 text-sm focus:ring-1 focus:ring-emerald-500 outline-none disabled:opacity-50';
export const input = `w-full ${inputBase}`;
export const mono = `${input} font-mono`;
export const monoBase = `${inputBase} font-mono`;
export const button = 'inline-flex items-center gap-1.5 px-3 py-1.5 text-sm rounded-md border border-[#3d3d3d] text-gray-300 hover:text-white hover:border-emerald-500/50 transition disabled:opacity-50 disabled:pointer-events-none';
export const primary = 'inline-flex items-center gap-1.5 px-3 py-1.5 text-sm font-medium rounded-md border border-emerald-500 bg-emerald-600 text-white hover:bg-emerald-500 transition disabled:opacity-50 disabled:pointer-events-none';
export const iconButton = 'p-1.5 rounded text-gray-500 hover:text-red-400 hover:bg-red-500/10';

export const textOf = (err: unknown, fallback: string) => (err instanceof Error && err.message ? err.message : fallback);

export const Field: React.FC<{ label: string; hint?: React.ReactNode; children: React.ReactNode }> = ({ label, hint, children }) => (
  <label className="block">
    <span className="block text-[11px] font-semibold text-gray-400 uppercase tracking-wider mb-1">{label}</span>
    {children}
    {hint && <span className="block text-xs text-gray-500 mt-1">{hint}</span>}
  </label>
);

export const EXPRESSION_HINT = 'Use {{msg.payload.id}} to put a value of msg, or {{env.NAME}} for a variable of AGENT_FLOWS_ENV.';
export const VALUE_HINT = 'A number, true, false, null or JSON keep their type; anything else is text. Quote it ("200") to send it as text.';

/** A field whose value keeps its type (see looseValue). */
export const ValueInput: React.FC<{ value: any; onChange: (value: any) => void; placeholder?: string; label?: string }> = ({ value, onChange, placeholder, label }) => (
  <input className={mono} value={looseText(value)} placeholder={placeholder} aria-label={label} onChange={(e) => onChange(looseValue(e.target.value))} spellCheck={false} />
);

/** Pairs name → value, such as headers or SQL parameters; the order is kept. */
export const KeyValueEditor: React.FC<{
  value: Record<string, string>;
  onChange: (value: Record<string, string>) => void;
  keyPlaceholder: string;
  valuePlaceholder: string;
  addLabel: string;
  /** The value a new name gets while its value is empty or still the one given for the old name. */
  valueFor?: (key: string) => string;
  /** Values to pick from a list next to each value. */
  options?: string[];
}> = ({ value, onChange, keyPlaceholder, valuePlaceholder, addLabel, valueFor, options }) => {
  const entries = Object.entries(value ?? {}) as [string, string][];
  const set = (list: [string, string][]) => onChange(Object.fromEntries(list));
  const rename = (p: [string, string], key: string): [string, string] =>
    [key, valueFor && (p[1] === '' || p[1] === valueFor(p[0])) ? valueFor(key) : p[1]];
  return (
    <div className="space-y-1.5">
      {entries.map(([k, v], i) => (
        <div key={i} className="flex gap-1.5">
          <input
            className={`${monoBase} w-2/5 min-w-0`}
            value={k}
            placeholder={keyPlaceholder}
            aria-label={keyPlaceholder}
            onChange={(e) => set(entries.map((p, j) => (j === i ? rename(p, e.target.value) : p)))}
          />
          <input
            className={`${monoBase} flex-1 min-w-0`}
            value={v}
            placeholder={valuePlaceholder}
            aria-label={valuePlaceholder}
            onChange={(e) => set(entries.map((p, j) => (j === i ? [p[0], e.target.value] : p)))}
          />
          {options && options.length > 0 && (
            <select className={`${monoBase} w-8 shrink-0 px-1 cursor-pointer`} value="" aria-label={`Pick a value for ${k || keyPlaceholder}`}
                    title="Pick a value of msg" onChange={(e) => e.target.value && set(entries.map((p, j) => (j === i ? [p[0], e.target.value] : p)))}>
              <option value="">▾</option>
              {options.map((o) => <option key={o} value={o}>{o}</option>)}
            </select>
          )}
          <button type="button" className={iconButton} aria-label={`Remove ${k || keyPlaceholder}`} onClick={() => set(entries.filter((_, j) => j !== i))}>
            <Trash2 className="w-3.5 h-3.5" />
          </button>
        </div>
      ))}
      <button
        type="button"
        className="inline-flex items-center gap-1 text-xs text-emerald-400 hover:text-emerald-300 disabled:opacity-50"
        disabled={entries.some(([k]) => k === '')}
        onClick={() => set([...entries, ['', '']])}
      >
        <Plus className="w-3.5 h-3.5" />{addLabel}
      </button>
    </div>
  );
};

/** JSON shown read-only, for the input and output of a node. */
export const JsonView: React.FC<{ label: string; value: any }> = ({ label, value }) => (
  <div>
    <span className="block text-[11px] font-semibold text-gray-400 uppercase tracking-wider mb-1">{label}</span>
    <pre className="max-h-56 overflow-auto text-xs font-mono text-gray-300 bg-[#141414] border border-[#2d2d2d] rounded-md p-2 whitespace-pre-wrap break-all">
      {value === undefined || value === null ? '—' : JSON.stringify(value, null, 2)}
    </pre>
  </div>
);
