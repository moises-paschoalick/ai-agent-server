import React, { useEffect, useState } from 'react';
import { ArrowLeft, ChevronDown, ChevronRight, Lock, RefreshCw, Sparkles, Workflow, Wrench, X } from 'lucide-react';
import Modal from './Modal';
import JsonEditor from './JsonEditor';
import ModelSelect from './ModelSelect';
import { AssistantForm, AssistantProposal, ModelInfo } from '../types';
import { apiService } from '../services/api';
import { TEMPERATURE_VALUES, TOP_P_VALUES, paramOptions, toAssistantForm } from '../services/mappers';
import { DESCRIPTION_LIMIT, ToolOrigin, onboardingBody, toolOrigin, withoutTool } from '../services/onboarding';

interface AssistantOnboardingProps {
  isOpen: boolean;
  models: ModelInfo[];
  onClose: () => void;
  onCreated: (assistant: any) => void;
}

const inputClass =
  'w-full bg-[#212121] border border-[#2d2d2d] rounded-md px-3 py-2 focus:ring-1 focus:ring-emerald-500 outline-none text-sm';

const Label: React.FC<{ children: React.ReactNode; htmlFor?: string }> = ({ children, htmlFor }) => (
  <label htmlFor={htmlFor} className="block text-xs font-semibold text-gray-400 uppercase tracking-wider mb-2">{children}</label>
);

const ORIGIN: Record<ToolOrigin, { label: string; icon: React.ReactNode; className: string }> = {
  new: { label: 'new tool', icon: <Wrench className="w-3.5 h-3.5" />, className: 'text-sky-300' },
  flow: { label: 'flow', icon: <Workflow className="w-3.5 h-3.5" />, className: 'text-emerald-300' },
  system: { label: 'system', icon: <Lock className="w-3.5 h-3.5" />, className: 'text-gray-400' },
};

const errorText = (err: unknown, fallback: string) => (err instanceof Error && err.message ? err.message : fallback);

/**
 * Creates an assistant in two steps: the name, what it will do and the model that answers; then the instructions and tools
 * proposed by the model the server recommends for that,
 * reviewed before anything is saved. Instructions are read-only here: after creating, they are edited in the System prompt.
 */
const AssistantOnboarding: React.FC<AssistantOnboardingProps> = ({ isOpen, models, onClose, onCreated }) => {
  const empty = () => toAssistantForm(null, models[0]?.id ?? '');
  const [form, setForm] = useState<AssistantForm>(empty);
  const [initialForm, setInitialForm] = useState(() => JSON.stringify(form));
  const [proposal, setProposal] = useState<AssistantProposal | null>(null);
  const [showMore, setShowMore] = useState(false);
  const [busy, setBusy] = useState<'generate' | 'create' | null>(null);
  const [error, setError] = useState<{ field?: keyof AssistantForm; message: string } | null>(null);
  const [systemNames, setSystemNames] = useState<string[]>([]);
  const [flowNames, setFlowNames] = useState<string[]>([]);

  useEffect(() => {
    if (!isOpen) return;
    const initial = empty();
    setForm(initial);
    setInitialForm(JSON.stringify(initial));
    setProposal(null);
    setShowMore(false);
    setBusy(null);
    setError(null);
    apiService.getTools().then((tools) => setSystemNames(tools.filter((t) => t.kind === 'system' || t.kind === 'internal').map((t) => t.name)))
      .catch(() => setSystemNames([]));
    // 404 with flows off: no flows
    apiService.listFlows().then((flows) => setFlowNames(flows.map((f) => f.tool_name).filter((n): n is string => !!n)))
      .catch(() => setFlowNames([]));
  }, [isOpen]); // eslint-disable-line react-hooks/exhaustive-deps -- not on models: a reload must not wipe what is typed

  const set = (field: keyof AssistantForm) => (value: string) => setForm((f) => ({ ...f, [field]: value }));

  const generate = async () => {
    if (!form.name.trim()) return setError({ field: 'name', message: 'Give the assistant a name.' });
    if (!form.description.trim()) return setError({ field: 'description', message: 'Say what the assistant will do.' });
    setBusy('generate');
    setError(null);
    try {
      setProposal(await apiService.generateAssistant(form.name.trim(), form.description.trim()));
    } catch (err) {
      setError({ message: errorText(err, 'The model could not propose an assistant.') });
    } finally {
      setBusy(null);
    }
  };

  /** Creates with the proposal, or blank (no instructions nor tools) when there is none. */
  const create = async (withProposal: AssistantProposal | null) => {
    const result = onboardingBody(form, withProposal);
    if (result.ok === false) {
      if (result.field === 'metadata' || result.field === 'temperature' || result.field === 'topP') setShowMore(true);
      return setError({ field: result.field, message: result.message });
    }
    setBusy('create');
    setError(null);
    try {
      onCreated(await apiService.createAssistant(result.body));
    } catch (err) {
      setError({ message: errorText(err, 'Failed to create the assistant.') });
    } finally {
      setBusy(null);
    }
  };

  const isDirty = JSON.stringify(form) !== initialForm;
  const fieldError = (field: keyof AssistantForm) =>
    error?.field === field ? <p className="text-[11px] text-red-400 mt-1">{error.message}</p> : null;

  const footer = (
    <div className="flex items-center gap-3">
      <p role="status" className="flex-1 min-w-0 text-xs text-red-400">{error && !error.field ? error.message : ''}</p>
      <button onClick={onClose} className="px-4 py-2 text-sm text-gray-400 hover:text-white transition">Cancel</button>
      {proposal ? (
        <>
          <button onClick={() => setProposal(null)} disabled={!!busy}
                  className="px-3 py-2 text-sm text-gray-300 hover:text-white flex items-center gap-1.5 disabled:opacity-50">
            <ArrowLeft className="w-4 h-4" />Back
          </button>
          <button onClick={generate} disabled={!!busy}
                  className="px-3 py-2 text-sm rounded border border-[#2d2d2d] text-gray-200 hover:border-emerald-500/50 flex items-center gap-1.5 disabled:opacity-50">
            <RefreshCw className={`w-4 h-4 ${busy === 'generate' ? 'animate-spin' : ''}`} />Generate again
          </button>
          <button onClick={() => create(proposal)} disabled={!!busy}
                  className="px-4 py-2 bg-emerald-600 hover:bg-emerald-500 disabled:opacity-50 text-white text-sm font-bold rounded shadow-lg transition">
            {busy === 'create' ? 'Creating...' : 'Create'}
          </button>
        </>
      ) : (
        <>
          <button onClick={() => create(null)} disabled={!!busy || !form.model}
                  className="px-3 py-2 text-sm text-gray-300 hover:text-white disabled:opacity-50" title="Create with the name only, without calling the model">
            Start blank
          </button>
          <button onClick={generate} disabled={!!busy || !form.model}
                  className="px-4 py-2 bg-emerald-600 hover:bg-emerald-500 disabled:opacity-50 text-white text-sm font-bold rounded shadow-lg transition flex items-center gap-2">
            <Sparkles className={`w-4 h-4 ${busy === 'generate' ? 'animate-pulse' : ''}`} />
            {busy === 'generate' ? 'Generating...' : 'Generate'}
          </button>
        </>
      )}
    </div>
  );

  return (
    <Modal isOpen={isOpen} onClose={onClose} closeOnEsc={!isDirty && !proposal} title={proposal ? `Review ${form.name.trim()}` : 'Create Assistant'} footer={footer}>
      {!proposal ? (
        <div className="space-y-4">
          <p className="text-xs text-gray-400">
            Say what the assistant is for. A model writes its instructions and picks or creates its tools; you review them before anything is saved.
          </p>
          <div>
            <Label htmlFor="onboarding-name">Name</Label>
            <input id="onboarding-name" className={inputClass} value={form.name} onChange={(e) => set('name')(e.target.value)} placeholder="Ex: Store attendant" />
            {fieldError('name')}
          </div>
          <div>
            <Label htmlFor="onboarding-goal">What will it do?</Label>
            <textarea id="onboarding-goal" rows={5} className={`${inputClass} resize-y`} value={form.description}
                      onChange={(e) => set('description')(e.target.value)} maxLength={2000}
                      placeholder="Ex: Answers store customers on Telegram about their orders by code, and passes anything else to the team." />
            <p className="text-[11px] text-gray-500 mt-1">
              Also saved as the assistant's description{form.description.length > DESCRIPTION_LIMIT ? `, cut to ${DESCRIPTION_LIMIT} characters` : ''}.
            </p>
            {fieldError('description')}
          </div>
          <div>
            <Label>Model</Label>
            <ModelSelect models={models} value={form.model} onChange={set('model')} className={inputClass} hasTools />
            <p className="text-[11px] text-gray-500 mt-1">Answers the chats. The instructions and tools are written by the model recommended for your provider; each Generate is a paid call to it.</p>
          </div>

          <div>
            <button type="button" onClick={() => setShowMore(!showMore)} className="flex items-center gap-1 text-xs text-gray-400 hover:text-white">
              {showMore ? <ChevronDown className="w-3 h-3" /> : <ChevronRight className="w-3 h-3" />}More settings
            </button>
            {showMore && (
              <div className="mt-3 space-y-4">
                <div className="grid grid-cols-2 gap-4">
                  <div>
                    <Label>Temperature</Label>
                    <select className={inputClass} value={form.temperature} onChange={(e) => set('temperature')(e.target.value)}>
                      {paramOptions(TEMPERATURE_VALUES, form.temperature).map((o) => <option key={o.value || 'default'} value={o.value}>{o.label}</option>)}
                    </select>
                    {fieldError('temperature')}
                  </div>
                  <div>
                    <Label>Top P</Label>
                    <select className={inputClass} value={form.topP} onChange={(e) => set('topP')(e.target.value)}>
                      {paramOptions(TOP_P_VALUES, form.topP).map((o) => <option key={o.value || 'default'} value={o.value}>{o.label}</option>)}
                    </select>
                    {fieldError('topP')}
                  </div>
                </div>
                <label className="flex items-start gap-2.5 cursor-pointer">
                  <input type="checkbox" className="mt-0.5 accent-emerald-500" checked={form.parallelToolCalls}
                         onChange={(e) => setForm((f) => ({ ...f, parallelToolCalls: e.target.checked }))} />
                  <span>
                    <span className="block text-sm text-gray-200">Parallel tool calls</span>
                    <span className="block text-[11px] text-gray-500">The model may ask for several tools in one answer. Turn it off for models that get the arguments wrong when they do this.</span>
                  </span>
                </label>
                <div>
                  <Label>Metadata</Label>
                  <JsonEditor value={form.metadata} onChange={set('metadata')} height="h-24" />
                  {fieldError('metadata')}
                </div>
              </div>
            )}
          </div>
        </div>
      ) : (
        <div className="space-y-5">
          <div>
            <Label>Instructions</Label>
            <pre className="max-h-72 overflow-auto whitespace-pre-wrap rounded-md border border-[#2d2d2d] bg-[#161616] px-3 py-2 text-xs text-gray-200 font-mono">
              {proposal.instructions}
            </pre>
            <p className="text-[11px] text-gray-500 mt-1">Read-only here. After creating, edit them in the sidebar's System Instructions.</p>
          </div>
          <div>
            <Label>Tools</Label>
            {proposal.tools.length === 0 ? (
              <p className="text-xs text-gray-500">No tools: the assistant only talks. Add tools later in the editor.</p>
            ) : (
              <ul className="space-y-2">
                {proposal.tools.map((t) => {
                  const origin = ORIGIN[toolOrigin(t.function.name, systemNames, flowNames)];
                  return (
                    <li key={t.function.name} className="flex items-start gap-2 rounded-md border border-[#2d2d2d] bg-[#1a1a1a] px-3 py-2">
                      <span className={`mt-0.5 ${origin.className}`}>{origin.icon}</span>
                      <div className="flex-1 min-w-0">
                        <p className="text-xs">
                          <span className="font-mono text-gray-100">{t.function.name}</span>
                          <span className={`ml-2 text-[10px] uppercase tracking-wider ${origin.className}`}>{origin.label}</span>
                        </p>
                        {t.function.description && <p className="text-[11px] text-gray-400 mt-0.5">{t.function.description}</p>}
                      </div>
                      <button onClick={() => setProposal(withoutTool(proposal, t.function.name))} aria-label={`Remove ${t.function.name}`}
                              title="Leave this tool out" className="text-gray-500 hover:text-red-400">
                        <X className="w-4 h-4" />
                      </button>
                    </li>
                  );
                })}
              </ul>
            )}
            <p className="text-[11px] text-gray-500 mt-2">
              New tools are answered by your client (or a flow you build for them); flows and system tools run on the server.
            </p>
          </div>
        </div>
      )}
    </Modal>
  );
};

export default AssistantOnboarding;
