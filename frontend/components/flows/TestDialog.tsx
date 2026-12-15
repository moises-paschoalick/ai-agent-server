import React, { useState } from 'react';
import Modal from '../Modal';
import { testArguments } from '../../services/flows';
import { Field, input, mono, primary } from './ui';

/** The arguments of a test, one field per property of the tool's schema; the last ones used come filled. */
const TestDialog: React.FC<{
  schema: Record<string, any>;
  last: Record<string, any> | null;
  running: boolean;
  onClose: () => void;
  onRun: (args: Record<string, any>) => void;
}> = ({ schema, last, running, onClose, onRun }) => {
  const properties: Record<string, any> = schema?.properties ?? {};
  const required: string[] = schema?.required ?? [];
  const [values, setValues] = useState<Record<string, any>>(() => testArguments(schema, last));
  // Objects and arrays are typed as JSON
  const [texts, setTexts] = useState<Record<string, string>>(() =>
    Object.fromEntries(Object.entries(values).filter(([, v]) => v !== null && typeof v === 'object').map(([k, v]) => [k, JSON.stringify(v, null, 2)])));
  const [error, setError] = useState<string | null>(null);

  const run = (e: React.FormEvent) => {
    e.preventDefault();
    const args: Record<string, any> = {};
    for (const [name, p] of Object.entries<any>(properties)) {
      let v = values[name];
      if (p?.type === 'object' || p?.type === 'array') {
        try {
          v = JSON.parse(texts[name] ?? '');
        } catch {
          setError(`${name} is not valid JSON.`);
          return;
        }
      }
      // An optional argument left empty is not sent, as the model would do
      if ((v === '' || v === null || v === undefined) && !required.includes(name)) continue;
      args[name] = v;
    }
    setError(null);
    onRun(args);
  };

  return (
    <Modal
      isOpen
      onClose={onClose}
      title="Test the draft"
      footer={
        <div className="flex items-center gap-2">
          <div className="flex-1 min-w-0">{error && <p role="alert" className="text-sm text-red-400">{error}</p>}</div>
          <button type="button" onClick={onClose} className="px-4 py-2 text-sm text-gray-400 hover:text-white">Cancel</button>
          <button type="submit" form="flow-test-form" disabled={running} className={primary}>{running ? 'Running…' : 'Run'}</button>
        </div>
      }
    >
      <form id="flow-test-form" onSubmit={run} className="space-y-3">
        <p className="text-xs text-gray-400">
          The arguments the model would send. The test really calls the APIs and databases of the flow, as a conversation would.
        </p>
        {Object.keys(properties).length === 0 && <p className="text-sm text-gray-400">The tool has no arguments.</p>}
        {Object.entries<any>(properties).map(([name, p]) => {
          const label = `${name}${required.includes(name) ? ' *' : ''} · ${p?.type ?? 'any'}`;
          if (p?.type === 'boolean') {
            return (
              <label key={name} className="flex items-center gap-2 text-sm text-gray-200">
                <input type="checkbox" className="accent-emerald-500" checked={!!values[name]} onChange={(e) => setValues({ ...values, [name]: e.target.checked })} />
                <span className="font-mono">{name}</span>
                {p.description && <span className="text-xs text-gray-500">{p.description}</span>}
              </label>
            );
          }
          if (p?.type === 'object' || p?.type === 'array') {
            return (
              <Field key={name} label={label} hint={p.description}>
                <textarea className={`${mono} text-xs`} rows={4} value={texts[name] ?? ''} onChange={(e) => setTexts({ ...texts, [name]: e.target.value })} />
              </Field>
            );
          }
          const numeric = p?.type === 'number' || p?.type === 'integer';
          return (
            <Field key={name} label={label} hint={p?.description}>
              <input
                className={numeric ? mono : input}
                type={numeric ? 'number' : 'text'}
                step={p?.type === 'integer' ? 1 : 'any'}
                value={values[name] ?? ''}
                required={required.includes(name)}
                autoFocus={name === Object.keys(properties)[0]}
                onChange={(e) => setValues({ ...values, [name]: numeric ? (e.target.value === '' ? null : Number(e.target.value)) : e.target.value })}
              />
            </Field>
          );
        })}
      </form>
    </Modal>
  );
};

export default TestDialog;
