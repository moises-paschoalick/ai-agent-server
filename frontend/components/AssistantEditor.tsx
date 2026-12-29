import React, { useEffect, useState } from 'react';
import { AlertTriangle, ChevronDown, ChevronRight, Copy, Lock, Plus, Save, ScrollText, Sparkles, Unlink, Workflow } from 'lucide-react';
import { FlowToolInfo, declaredNames, flowToolStates, withoutFunction } from '../services/flows';
import Modal from './Modal';
import JsonEditor from './JsonEditor';
import ToolGenerator from './ToolGenerator';
import KnowledgeSection from './KnowledgeSection';
import McpSection from './McpSection';
import ModelSelect from './ModelSelect';
import { AssistantForm, ModelInfo } from '../types';
import { ApiError, apiService } from '../services/api';
import { knowledgeBody, withFileSearch } from '../services/knowledge';
import {
  declaresClientTools,
  TEMPERATURE_VALUES,
  TOP_P_VALUES,
  appendTool,
  declaredSystemTools,
  fromAssistantForm,
  paramOptions,
  refusesSampling,
  SAMPLING_NOTICE,
  toAssistantForm,
  toAssistantTool,
  toggleSystemTool,
} from '../services/mappers';

interface AssistantEditorProps {
  isOpen: boolean;
  /** The /v1 assistant to edit, or null to create one. */
  assistant: any | null;
  models: ModelInfo[];
  onClose: () => void;
  onSaved: (assistant: any) => void;
  /** Closes the editor and opens the System prompt of the assistant, the only place where its instructions are edited. */
  onEditInstructions: () => void;
}

const inputClass =
  'w-full bg-[#212121] border border-[#2d2d2d] rounded-md px-3 py-2 focus:ring-1 focus:ring-emerald-500 outline-none text-sm';

const Label: React.FC<{ children: React.ReactNode }> = ({ children }) => (
  <label className="block text-xs font-semibold text-gray-400 uppercase tracking-wider mb-2">{children}</label>
);

/** Create or edit a /v1 assistant. Backend errors stay in the modal, with what was typed. */
const AssistantEditor: React.FC<AssistantEditorProps> = ({ isOpen, assistant, models, onClose, onSaved, onEditInstructions }) => {
  const [form, setForm] = useState<AssistantForm>(() => toAssistantForm(assistant, models[0]?.id ?? ''));
  const [initialForm, setInitialForm] = useState(() => JSON.stringify(form));
  const [error, setError] = useState<{ field?: keyof AssistantForm; message: string } | null>(null);
  const [isSaving, setIsSaving] = useState(false);
  const [copied, setCopied] = useState(false);
  const [showRaw, setShowRaw] = useState(false);
  // Generate tool panel: the generated tool (OpenAI format, editable) waits here until Add
  const [showGenerator, setShowGenerator] = useState(false);
  const [generatedTool, setGeneratedTool] = useState('');
  const [generatorError, setGeneratorError] = useState<string | null>(null);
  // Server-run tools (GET /tools, kind "system" or "internal"): declared as {type:function, function:{name}}
  const [systemTools, setSystemTools] = useState<{ name: string; description: string }[]>([]);
  // Functions that declare a flow: the server keeps the flow's definition in them, so they are not edited here
  const [flowTools, setFlowTools] = useState<Record<string, FlowToolInfo>>({});

  useEffect(() => {
    if (!isOpen) return;
    apiService
      .getTools()
      .then((tools) => setSystemTools(tools.filter((t) => t.kind === 'system' || t.kind === 'internal').map((t) => ({ name: t.name, description: t.description ?? '' }))))
      .catch(() => setSystemTools([]));
    // 404 with flows off: no flow tools
    apiService.listFlows().then((flows) => setFlowTools(flowToolStates(flows))).catch(() => setFlowTools({}));
  }, [isOpen]);

  useEffect(() => {
    if (isOpen) {
      const initial = toAssistantForm(assistant, models[0]?.id ?? '');
      setForm(initial);
      setInitialForm(JSON.stringify(initial));
      setError(null);
      setCopied(false);
      setShowRaw(false);
      setShowGenerator(false);
      setGeneratedTool('');
      setGeneratorError(null);
    }
  }, [isOpen, assistant]); // not on models: a reload of the list must not wipe what is being typed

  const set = (field: Exclude<keyof AssistantForm, 'knowledge' | 'parallelToolCalls'>) => (value: string) => setForm((f) => ({ ...f, [field]: value }));

  /** Adds the generated tool to the tools JSON of the form; the assistant changes only on Save. */
  const addGeneratedTool = () => {
    const result = appendTool(form.tools, generatedTool);
    if ('error' in result) {
      setGeneratorError(result.error);
      return;
    }
    set('tools')(result.tools);
    setGeneratedTool('');
    setGeneratorError(null);
    setShowGenerator(false);
  };

  const save = async () => {
    const result = fromAssistantForm(form);
    if (result.ok === false) {
      setError({ field: result.field, message: result.message });
      return;
    }
    setIsSaving(true);
    setError(null);
    try {
      const body = { ...result.body, ...knowledgeBody(form.knowledge, assistant) };
      const saved = assistant ? await apiService.updateAssistant(assistant.id, body) : await apiService.createAssistant(body);
      onSaved(saved);
    } catch (err) {
      const inKnowledge = err instanceof ApiError && err.param?.startsWith('tool_resources');
      setError({ field: inKnowledge ? 'knowledge' : undefined, message: err instanceof Error && err.message ? err.message : 'Failed to save the assistant.' });
    } finally {
      setIsSaving(false);
    }
  };

  // Only Save writes. Cancel and X close at once; Esc closes only when nothing was typed
  const isDirty = JSON.stringify(form) !== initialForm;

  const copyId = async () => {
    try {
      await navigator.clipboard.writeText(assistant.id);
      setCopied(true);
    } catch {
      setError({ message: 'The browser did not allow copying the id.' });
    }
  };

  const fieldError = (field: keyof AssistantForm) =>
    error?.field === field ? <p className="text-[11px] text-red-400 mt-1">{error.message}</p> : null;

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      closeOnEsc={!isDirty}
      title={assistant ? 'Edit Assistant' : 'Create Assistant'}
      footer={
        <div className="flex items-center gap-3">
          <p role="status" className={`flex-1 min-w-0 text-xs ${error ? 'text-red-400' : 'text-amber-400'}`}>
            {error ? error.message : isDirty ? 'Not saved yet' : ''}
          </p>
          <button onClick={onClose} className="px-4 py-2 text-sm text-gray-400 hover:text-white transition">
            Cancel
          </button>
          <button
            onClick={save}
            disabled={isSaving || !form.model}
            className="px-4 py-2 bg-emerald-600 hover:bg-emerald-500 disabled:opacity-50 text-white text-sm font-bold rounded shadow-lg transition flex items-center space-x-2"
          >
            <Save className="w-4 h-4" />
            <span>{isSaving ? 'Saving...' : assistant ? 'Save changes' : 'Create assistant'}</span>
          </button>
        </div>
      }
    >
      <div className="space-y-4">
        {assistant && (
          <div className="flex items-center gap-2 text-xs">
            <code className="font-mono text-gray-400 break-all">{assistant.id}</code>
            <button onClick={copyId} className="text-gray-400 hover:text-white shrink-0" title="Copy id">
              <Copy className="w-4 h-4" />
            </button>
            {copied && <span className="text-[10px] text-emerald-400">copied</span>}
          </div>
        )}

        <div className="grid grid-cols-2 gap-4">
          <div>
            <Label>Name</Label>
            <input className={inputClass} value={form.name} onChange={(e) => set('name')(e.target.value)} placeholder="Ex: Weather" />
          </div>
          <div>
            <Label>Model</Label>
            <ModelSelect
              models={models}
              value={form.model}
              onChange={set('model')}
              className={inputClass}
              hasTools={declaresClientTools(form.tools, systemTools.map((t) => t.name))}
            />
          </div>
        </div>

        <div>
          <Label>Description</Label>
          <input className={inputClass} value={form.description} onChange={(e) => set('description')(e.target.value)} />
        </div>

        <div className="flex items-center gap-3 rounded-md border border-[#2d2d2d] bg-[#1a1a1a] px-3 py-2.5">
          <ScrollText className="w-4 h-4 text-gray-500 shrink-0" />
          <p className="flex-1 text-xs text-gray-400">
            Instructions are edited in the sidebar's <span className="text-gray-200">System Instructions</span>. Saving this editor keeps them as they are.
          </p>
          <button type="button" onClick={onEditInstructions}
                  className="shrink-0 px-2.5 py-1 text-xs rounded border border-[#2d2d2d] text-emerald-400 hover:text-emerald-300 hover:border-emerald-500/50">
            Edit instructions
          </button>
        </div>

        {refusesSampling(models.find((m) => m.id === form.model)) && (
          <p role="note" className="flex items-start gap-2 rounded-md border border-amber-500/40 bg-amber-500/10 px-3 py-2 text-xs text-amber-300">
            <AlertTriangle size={14} className="mt-0.5 shrink-0" />
            {SAMPLING_NOTICE}
          </p>
        )}

        <div className="grid grid-cols-2 gap-4">
          <div>
            <Label>Temperature</Label>
            <select className={inputClass} value={form.temperature} onChange={(e) => set('temperature')(e.target.value)}>
              {paramOptions(TEMPERATURE_VALUES, form.temperature).map((o) => (
                <option key={o.value || 'default'} value={o.value}>{o.label}</option>
              ))}
            </select>
            <p className="text-[11px] text-gray-500 mt-1">How varied the answers are: low repeats the most likely wording, high takes more risks.</p>
            {fieldError('temperature')}
          </div>
          <div>
            <Label>Top P</Label>
            <select className={inputClass} value={form.topP} onChange={(e) => set('topP')(e.target.value)}>
              {paramOptions(TOP_P_VALUES, form.topP).map((o) => (
                <option key={o.value || 'default'} value={o.value}>{o.label}</option>
              ))}
            </select>
            <p className="text-[11px] text-gray-500 mt-1">How many word choices the model considers: low keeps only the most likely ones. Usually change this or temperature, not both.</p>
            {fieldError('topP')}
          </div>
        </div>

        <label className="flex items-start gap-2.5 cursor-pointer">
          <input type="checkbox" className="mt-0.5 accent-emerald-500" checked={form.parallelToolCalls}
                 onChange={(e) => setForm((f) => ({ ...f, parallelToolCalls: e.target.checked }))} />
          <span>
            <span className="block text-sm text-gray-200">Parallel tool calls</span>
            <span className="block text-[11px] text-gray-500">
              The model may ask for several tools in one answer, such as two flows, which saves a call to the model. They still run one after
              the other, in order. Turn it off for models that get the arguments wrong when they do this.
            </span>
          </span>
        </label>

        <div>
          <Label>Knowledge</Label>
          <KnowledgeSection
            chosen={form.knowledge}
            tools={form.tools}
            onChange={(knowledge) => setForm((f) => ({ ...f, knowledge, tools: withFileSearch(f.tools, knowledge.length > 0) }))}
            onTurnOn={() => setForm((f) => ({ ...f, tools: withFileSearch(f.tools, true) }))}
          />
          {fieldError('knowledge')}
        </div>

        <McpSection
          tools={form.tools}
          assistantId={assistant?.id ?? null}
          label={<Label>MCP servers</Label>}
          onChange={set('tools')}
        />

        {systemTools.length > 0 && (
          <div>
            <Label>System tools</Label>
            <p className="text-[11px] text-gray-500 mb-2">Run on the server. With AGENT_SYSTEM_TOOLS_MODE=declared, only the checked ones are offered.</p>
            {(() => {
              const names = systemTools.map((t) => t.name);
              const declared = declaredSystemTools(form.tools, names);
              let valid = true;
              try {
                valid = Array.isArray(JSON.parse(form.tools));
              } catch {
                valid = false;
              }
              return (
                <div className="grid grid-cols-2 gap-2">
                  {systemTools.map((t) => (
                    <label key={t.name} className={`flex items-start gap-2 text-xs ${valid ? 'cursor-pointer' : 'opacity-50'}`} title={t.description}>
                      <input
                        type="checkbox"
                        className="mt-0.5 accent-emerald-500"
                        disabled={!valid}
                        checked={declared.includes(t.name)}
                        onChange={(e) => set('tools')(toggleSystemTool(form.tools, t.name, e.target.checked))}
                      />
                      <span className="font-mono text-gray-300 flex items-center gap-1">
                        <Lock className="w-3 h-3 text-gray-500" />
                        {t.name}
                      </span>
                    </label>
                  ))}
                  {!valid && <p className="col-span-2 text-[11px] text-gray-500">Fix the tools JSON to change the system tools.</p>}
                </div>
              );
            })()}
          </div>
        )}

        <div>
          <div className="flex items-center justify-between mb-2">
            <label className="block text-xs font-semibold text-gray-400 uppercase tracking-wider">Tools (OpenAI format)</label>
            <button
              type="button"
              onClick={() => setShowGenerator(!showGenerator)}
              className="flex items-center gap-1 text-xs text-emerald-400 hover:text-emerald-300"
            >
              <Sparkles className="w-3.5 h-3.5" />
              Generate tool
            </button>
          </div>
          {showGenerator && (
            <div className="mb-3 space-y-2">
              <ToolGenerator
                onGenerated={(tool) => {
                  setGeneratedTool(JSON.stringify(toAssistantTool(tool.name, tool.description ?? '', tool.parameters ?? {}), null, 2));
                  setGeneratorError(null);
                }}
              />
              {generatedTool && (
                <>
                  <JsonEditor value={generatedTool} onChange={setGeneratedTool} height="h-48" />
                  <div className="flex items-center justify-end">
                    <button
                      type="button"
                      onClick={addGeneratedTool}
                      className="px-3 py-1.5 bg-emerald-600 hover:bg-emerald-500 text-white text-xs font-bold rounded transition flex items-center gap-1"
                    >
                      <Plus className="w-3.5 h-3.5" />
                      Add
                    </button>
                  </div>
                </>
              )}
              {generatorError && <p className="text-xs text-red-400">{generatorError}</p>}
            </div>
          )}
          {(() => {
            let declared: string[] = [];
            try {
              declared = declaredNames(JSON.parse(form.tools)).filter((n) => flowTools[n]);
            } catch {
              declared = [];
            }
            if (!declared.length) return null;
            return (
              <div className="mb-3 rounded-md border border-emerald-500/20 bg-emerald-500/5 p-2.5">
                <p className="text-[11px] text-gray-400 mb-2">
                  Tool flows: name, description and arguments come from the flow and are edited in the flow editor (Channels → 2. Run).
                  Changes to them in the JSON below are replaced by the flow's on save.
                </p>
                <ul className="space-y-1">
                  {declared.map((name) => (
                    <li key={name} className="flex items-center gap-2 text-xs">
                      <Workflow className="w-3.5 h-3.5 text-emerald-400" />
                      <span className="font-mono text-gray-200">{name}</span>
                      <span className={flowTools[name].state === 'published' ? 'text-emerald-300' : 'text-amber-300'}>
                        {flowTools[name].state === 'published' ? 'published' : 'not published · left out of runs'}
                      </span>
                      <button
                        type="button"
                        onClick={() => set('tools')(JSON.stringify(withoutFunction(JSON.parse(form.tools), name), null, 2))}
                        className="ml-auto inline-flex items-center gap-1 text-gray-400 hover:text-red-400"
                        title="Remove from this assistant (the flow stays)"
                      >
                        <Unlink className="w-3 h-3" />Remove
                      </button>
                    </li>
                  ))}
                </ul>
              </div>
            );
          })()}
          <JsonEditor value={form.tools} onChange={set('tools')} height="h-56" />
          {fieldError('tools')}
        </div>

        <div>
          <Label>Metadata</Label>
          <JsonEditor value={form.metadata} onChange={set('metadata')} height="h-24" />
          {fieldError('metadata')}
        </div>

        {assistant && (
          <div>
            <button onClick={() => setShowRaw(!showRaw)} className="flex items-center gap-1 text-xs text-gray-400 hover:text-white">
              {showRaw ? <ChevronDown className="w-3 h-3" /> : <ChevronRight className="w-3 h-3" />}
              Full JSON (as saved)
            </button>
            {showRaw && (
              <div className="mt-2">
                <JsonEditor value={JSON.stringify(assistant, null, 2)} onChange={() => {}} readOnly height="h-64" />
              </div>
            )}
          </div>
        )}
      </div>
    </Modal>
  );
};

export default AssistantEditor;
