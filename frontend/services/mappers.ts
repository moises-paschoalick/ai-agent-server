import { AssistantDetail, AssistantForm, AssistantSummary, AssistantToolView, Message, MessageFile, MessageRole, ModelInfo, Thread, ThreadGroup, ToolDefinition } from '../types';
import { linkedBases } from './knowledge';

/** Short form of a thread id for labels: thread_abc...xyz → abc…xyz. */
export function shortId(id: string): string {
  const raw = id.replace(/^thread_/, '');
  return raw.length > 10 ? `${raw.slice(0, 4)}…${raw.slice(-4)}` : raw;
}

/** GET /threads/summaries: seconds become ms; the name falls back to the short id. */
export function toThreads(summaries: any[]): Thread[] {
  return summaries.map((s) => ({
    conversation_id: s.conversation_id,
    name: s.title || shortId(s.conversation_id),
    title: s.title ?? null,
    assistantId: s.assistant_id ?? null,
    messageCount: s.message_count ?? 0,
    createdAt: (s.created_at ?? 0) * 1000,
    lastActivityAt: (s.last_activity_at ?? s.created_at ?? 0) * 1000,
    contact: s.contact ?? null,
  }));
}

/**
 * Groups of the thread menu: the selected assistant first, then the others by their most recent
 * thread, and "no assistant" last. A deleted assistant is shown by its id. The query matches the
 * title or the id, ignoring case; groups left empty are dropped.
 */
export function groupThreads(
  threads: Thread[],
  assistants: { id: string; name: string | null }[],
  selectedId: string | null,
  query = '',
): ThreadGroup[] {
  const q = query.trim().toLowerCase();
  const matches = (t: Thread) =>
    !q || t.conversation_id.toLowerCase().includes(q) || (t.title ?? '').toLowerCase().includes(q);
  const names = new Map(assistants.map((a) => [a.id, a.name ?? '(unnamed)']));
  const byAssistant = new Map<string | null, Thread[]>();
  for (const t of threads.filter(matches)) {
    const list = byAssistant.get(t.assistantId) ?? [];
    list.push(t);
    byAssistant.set(t.assistantId, list);
  }
  const groups: ThreadGroup[] = [...byAssistant.entries()].map(([assistantId, list]) => ({
    assistantId,
    label: assistantId === null ? 'No assistant' : names.get(assistantId) ?? assistantId,
    threads: [...list].sort((a, b) => b.lastActivityAt - a.lastActivityAt),
  }));
  const rank = (g: ThreadGroup) => (g.assistantId === null ? 2 : g.assistantId === selectedId ? 0 : 1);
  return groups.sort((a, b) => rank(a) - rank(b) || b.threads[0].lastActivityAt - a.threads[0].lastActivityAt);
}

/** "now", "5 min", "3 h", "2 d": time since a moment, for the thread menu. */
export function timeAgo(ms: number, now = Date.now()): string {
  const minutes = Math.floor((now - ms) / 60000);
  if (minutes < 1) return 'now';
  if (minutes < 60) return `${minutes} min`;
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return `${hours} h`;
  return `${Math.floor(hours / 24)} d`;
}

/**
 * Function tools of a /v1 assistant as the sidebar shows them. A tool named like a system tool is a
 * declaration of it: read-only here, changed with the editor's checkboxes.
 */
export function toAssistantToolDefinitions(tools: any[], systemNames: string[] = []): ToolDefinition[] {
  return (tools ?? [])
    .filter((t) => t?.type === 'function' && t.function?.name)
    .map((t) => ({
      id: t.function.name,
      name: t.function.name,
      description: t.function.description ?? '',
      inputStructure: JSON.stringify(t.function.parameters ?? { type: 'object', properties: {} }, null, 2),
      is_system: systemNames.includes(t.function.name),
    }));
}

/** System tools declared in the tools JSON of the editor; [] when the JSON is not a valid list. */
export function declaredSystemTools(toolsJson: string, systemNames: string[]): string[] {
  try {
    const tools = JSON.parse(toolsJson);
    if (!Array.isArray(tools)) return [];
    return systemNames.filter((name) => tools.some((t: any) => t?.type === 'function' && t.function?.name === name));
  } catch {
    return [];
  }
}

/**
 * Declares (on) or removes (off) a system tool in the tools JSON of the editor, keeping the other
 * tools. Invalid JSON is returned untouched, so the editor keeps showing its error.
 */
export function toggleSystemTool(toolsJson: string, name: string, on: boolean): string {
  let tools: any;
  try {
    tools = JSON.parse(toolsJson);
  } catch {
    return toolsJson;
  }
  if (!Array.isArray(tools)) return toolsJson;
  const others = tools.filter((t: any) => !(t?.type === 'function' && t.function?.name === name));
  return JSON.stringify(on ? [...others, { type: 'function', function: { name } }] : others, null, 2);
}

export type AppendToolResult = { tools: string } | { error: string };

/**
 * Adds a tool (JSON text in the OpenAI format) to the end of the tools JSON of the assistant editor.
 * Refuses, with the reason, invalid JSON on either side, a tool without a function name, or a name
 * already in the list.
 */
export function appendTool(toolsJson: string, toolJson: string): AppendToolResult {
  let tools: any;
  try {
    tools = JSON.parse(toolsJson.trim() === '' ? '[]' : toolsJson);
  } catch {
    return { error: 'Fix the tools JSON before adding a tool.' };
  }
  if (!Array.isArray(tools)) return { error: 'The tools JSON must be an array.' };
  let tool: any;
  try {
    tool = JSON.parse(toolJson);
  } catch {
    return { error: 'The generated tool is not valid JSON.' };
  }
  const name = tool?.function?.name;
  if (tool?.type !== 'function' || typeof name !== 'string' || !name.trim()) {
    return { error: 'The tool needs {"type":"function","function":{"name":...}}.' };
  }
  if (tools.some((t: any) => t?.function?.name === name)) {
    return { error: `A tool named "${name}" already exists.` };
  }
  return { tools: JSON.stringify([...tools, tool], null, 2) };
}

/** Tool of the sidebar modal as a /v1 assistant tool (OpenAI format). */
export function toAssistantTool(name: string, description: string, parameters: unknown) {
  return { type: 'function', function: { name, description, parameters } };
}

/** GET /tools: system and internal tools (kind "system" / "internal") run on the server and are read-only in the UI. */
export function toTools(views: any[]): ToolDefinition[] {
  return views.map((t) => ({
    id: t.name,
    name: t.name,
    description: t.description ?? '',
    inputStructure: JSON.stringify(t.parameters ?? {}, null, 2),
    is_system: t.kind === 'system' || t.kind === 'internal',
  }));
}

/** A model known only by its id (the current value, or one typed in the selector). */
export function modelFromId(id: string): ModelInfo {
  const colon = id.indexOf(':');
  return { id, owned_by: colon > 0 ? id.slice(0, colon) : 'other', display_name: null, context_window: null, favorite: false };
}

/** Options of the model selector: the listed models, plus the current one when it is not listed. */
export function modelOptions(models: ModelInfo[], current: string): ModelInfo[] {
  return current && !models.some((m) => m.id === current) ? [modelFromId(current), ...models] : models;
}

/** Models whose id or display name contains the query, ignoring case (an empty query keeps all). */
export function filterModels(models: ModelInfo[], query: string): ModelInfo[] {
  const q = query.trim().toLowerCase();
  if (!q) return models;
  return models.filter((m) => m.id.toLowerCase().includes(q) || (m.display_name ?? '').toLowerCase().includes(q));
}

export type ModelCategory = 'all' | 'text' | 'image' | 'ocr';

/** Vision models known for reading documents and text in images, besides any id containing "ocr". */
const OCR_MODELS = /ocr|qwen[^/]*-vl|pixtral|gemini-(2\.5|3)|gpt-5|claude-(sonnet|opus)|mistral-(medium|small)-3/i;

/**
 * Categories of a model: "text" replies in text only (no generated images, what a bot needs), "image"
 * reads images, "ocr" is good at text in images and documents.
 */
export function modelCategories(m: ModelInfo): Exclude<ModelCategory, 'all'>[] {
  const image = (m.input_modalities ?? []).includes('image');
  const ocr = /ocr/i.test(m.id) || (image && OCR_MODELS.test(m.id));
  const categories: Exclude<ModelCategory, 'all'>[] = [];
  if (!drawsImages(m)) categories.push('text');
  if (image) categories.push('image');
  if (ocr) categories.push('ocr');
  return categories;
}

/** The model also returns images; the API uses only its text reply. */
export function drawsImages(m: ModelInfo | null): boolean {
  return (m?.output_modalities ?? []).includes('image');
}

/** Shown under the selector when the chosen model also returns images. */
export const IMAGE_OUTPUT_NOTICE = 'This model also generates images, but only its text reply is used here.';

/** The model refuses temperature and top P (newer Anthropic models): the server leaves them out. */
export function refusesSampling(m: ModelInfo | null | undefined): boolean {
  return m?.supports_sampling === false;
}

/** Shown on the assistant editor when the chosen model refuses temperature and top P. */
export const SAMPLING_NOTICE = 'This model does not accept temperature or top P, so they are not sent: it uses its own defaults.';

/** The provider says the model takes no tools. */
export function takesNoTools(m: ModelInfo | null): boolean {
  return m?.supports_tools === false;
}

/** Warning for a model that takes no tools: the system tools are left out, and declared tools make the run fail. */
export function noToolsNotice(m: ModelInfo | null, hasTools: boolean): string | null {
  if (!takesNoTools(m)) return null;
  return hasTools
    ? "This model does not support tools. Remove the assistant's tools or choose another model."
    : 'This model does not support tools, so the system tools are left out.';
}

/** The tools JSON of the editor declares a tool that is not a system tool; false when the JSON is not a valid list. */
export function declaresClientTools(toolsJson: string, systemNames: string[]): boolean {
  try {
    const tools = JSON.parse(toolsJson);
    return Array.isArray(tools) && tools.some((t: any) => !systemNames.includes(t?.function?.name));
  } catch {
    return false;
  }
}

export function inCategory(m: ModelInfo, category: ModelCategory): boolean {
  return category === 'all' || modelCategories(m).includes(category);
}

export type ModelSort = 'value' | 'quality' | 'popular' | 'price';

export const MODEL_SORTS: { id: ModelSort; label: string; hint: string }[] = [
  { id: 'value', label: 'Best value', hint: 'Intelligence per dollar' },
  { id: 'quality', label: 'Quality', hint: 'Intelligence index, best first' },
  { id: 'popular', label: 'Popular', hint: "OpenRouter's weekly top" },
  { id: 'price', label: 'Price', hint: 'Cheapest first (input + output per 1M tokens)' },
];

/** Input and output price weighted 3 to 1, as Artificial Analysis blends them. */
function blendedPrice(m: ModelInfo): number | null {
  return m.pricing ? (3 * m.pricing.input + m.pricing.output) / 4 : null;
}

/** The value a sort orders by, lower first; Infinity when unknown, so the model goes last. */
function sortKey(m: ModelInfo, sort: ModelSort): number {
  const intelligence = m.scores?.intelligence ?? null;
  switch (sort) {
    case 'quality':
      return intelligence === null ? Infinity : -intelligence;
    case 'popular':
      return m.scores?.popularity ?? Infinity;
    case 'value': {
      const price = blendedPrice(m);
      return intelligence === null || price === null || price === 0 ? Infinity : -intelligence / price;
    }
    default:
      return priceOf(m);
  }
}

/** Both prices are zero: usually for testing, with low limits. */
export function isFree(m: ModelInfo): boolean {
  return !!m.pricing && m.pricing.input === 0 && m.pricing.output === 0;
}

/**
 * Favorites in their order; then the models that answer only in text before those that also return
 * images; in each group by the chosen sort (unknown values last), then the newest, then by id.
 */
export function sortModels(models: ModelInfo[], sort: ModelSort = 'price'): ModelInfo[] {
  return models
    .map((m, i) => ({ m, i }))
    .sort((a, b) => {
      if (a.m.favorite !== b.m.favorite) return a.m.favorite ? -1 : 1;
      if (a.m.favorite) return a.i - b.i;
      if (drawsImages(a.m) !== drawsImages(b.m)) return drawsImages(a.m) ? 1 : -1;
      const ka = sortKey(a.m, sort);
      const kb = sortKey(b.m, sort);
      if (ka !== kb) return ka < kb ? -1 : 1;
      const byDate = (b.m.created ?? 0) - (a.m.created ?? 0);
      return byDate !== 0 ? byDate : a.m.id.localeCompare(b.m.id);
    })
    .map(({ m }) => m);
}

export interface ModelSection {
  provider: string;
  models: ModelInfo[];
}

/** One section per `owned_by` (aliases first, then in order of appearance), each sorted by `sortModels`. */
export function modelSections(models: ModelInfo[], sort: ModelSort = 'price'): ModelSection[] {
  const byProvider = new Map<string, ModelInfo[]>();
  for (const m of models) {
    const list = byProvider.get(m.owned_by) ?? [];
    list.push(m);
    byProvider.set(m.owned_by, list);
  }
  const providers = [...byProvider.keys()].sort((a, b) => (a === 'alias' ? -1 : b === 'alias' ? 1 : 0));
  return providers.map((provider) => ({ provider, models: sortModels(byProvider.get(provider)!, sort) }));
}

const PROVIDERS: Record<string, { label: string; site?: string; model?: (name: string) => string }> = {
  alias: { label: 'Aliases' },
  openai: {
    label: 'OpenAI',
    site: 'https://platform.openai.com/docs/models',
    model: (n) => `https://platform.openai.com/docs/models/${n}`,
  },
  anthropic: { label: 'Anthropic', site: 'https://docs.anthropic.com/en/docs/about-claude/models/overview' },
  gemini: { label: 'Google Gemini', site: 'https://ai.google.dev/gemini-api/docs/models' },
  openrouter: { label: 'OpenRouter', site: 'https://openrouter.ai/models', model: (n) => `https://openrouter.ai/${n}` },
  xai: { label: 'xAI', site: 'https://docs.x.ai/docs/models', model: (n) => `https://docs.x.ai/docs/models/${n}` },
};

export function providerLabel(provider: string): string {
  return PROVIDERS[provider]?.label ?? provider;
}

/** The provider's model catalog page, if known. */
export function providerSite(provider: string): string | null {
  return PROVIDERS[provider]?.site ?? null;
}

/** The model's own page on the provider's site, else the provider's catalog; null for aliases and unknown providers. */
export function modelPage(m: ModelInfo): string | null {
  const known = PROVIDERS[m.owned_by];
  if (!known?.site) return null;
  const name = m.id.slice(m.owned_by.length + 1);
  return known.model && m.id.startsWith(`${m.owned_by}:`) ? known.model(name) : known.site;
}

/** 1048576 → "1M", 200000 → "200K". */
/** Input + output price per 1M tokens; Infinity when unknown, so it sorts last. */
function priceOf(m: ModelInfo): number {
  return m.pricing ? m.pricing.input + m.pricing.output : Infinity;
}

function dollars(value: number): string {
  return '$' + +value.toFixed(value > 0 && value < 0.1 ? 3 : 2);
}

/** "$0.3 / $2.5" (input / output per 1M tokens), "Free", or null when unknown. */
export function formatPrice(pricing: ModelInfo['pricing']): string | null {
  if (!pricing) return null;
  if (pricing.input === 0 && pricing.output === 0) return 'Free';
  return dollars(pricing.input) + ' / ' + dollars(pricing.output);
}

/**
 * US$ of a cost: two decimals from one cent, else four significant digits ($0.0011); "no price" when unknown.
 */
export function formatCost(usd: number | null | undefined): string {
  if (usd === null || usd === undefined || Number.isNaN(usd)) return 'no price';
  if (usd === 0) return '$0';
  if (Math.abs(usd) >= 0.01) return `$${usd.toFixed(2)}`;
  const decimals = Math.min(12, 3 - Math.floor(Math.log10(Math.abs(usd))));
  return `$${usd.toFixed(decimals).replace(/0+$/, '')}`;
}

/** What an embedding call was for, as GET /usage/costs names it. */
export function embeddingUse(operation: string | null): string {
  if (operation === 'index') return 'Indexing documents';
  if (operation === 'search') return 'Searches';
  if (operation === 'check') return 'Model check, on creating a base';
  return operation ?? 'Other';
}

/** Token count with thousands separators: 12,345. */
export function formatTokens(tokens: number): string {
  return tokens.toLocaleString('en-US');
}

/** Start of today in this browser's time zone, as an ISO instant (the "Today" period). */
export function startOfToday(now: Date = new Date()): string {
  return new Date(now.getFullYear(), now.getMonth(), now.getDate()).toISOString();
}

export function formatContext(tokens: number | null): string | null {
  if (!tokens) return null;
  if (tokens >= 1_000_000) return `${+(tokens / 1_000_000).toFixed(1)}M`;
  return `${Math.round(tokens / 1000)}K`;
}

/** GET /v1/assistants item: created_at comes in seconds. */
export function toAssistantSummary(a: any): AssistantSummary {
  return {
    id: a.id,
    name: a.name ?? null,
    model: a.model,
    toolCount: (a.tools ?? []).length,
    createdAt: (a.created_at ?? 0) * 1000,
  };
}

/** GET /v1/assistants/{id}: every field, plus the JSON as received. */
export function toAssistantDetail(a: any): AssistantDetail {
  const tools: AssistantToolView[] = (a.tools ?? []).map((t: any) =>
    t.type === 'function' && t.function
      ? { name: t.function.name, description: t.function.description ?? undefined, parameters: t.function.parameters ?? undefined }
      : { name: t.type === 'mcp' ? `mcp: ${t.server_label} (${(t.allowed_tools ?? []).length})` : t.type },
  );
  return {
    ...toAssistantSummary(a),
    description: a.description ?? null,
    instructions: a.instructions ?? null,
    tools,
    metadata: a.metadata ?? {},
    temperature: a.temperature ?? null,
    topP: a.top_p ?? null,
    parallelToolCalls: a.parallel_tool_calls !== false,
    responseFormat: a.response_format ?? null,
    raw: a,
  };
}

/** Editor fields of an existing assistant (or an empty one with the given model). */
export function toAssistantForm(a: any | null, defaultModel = ''): AssistantForm {
  return {
    name: a?.name ?? '',
    description: a?.description ?? '',
    model: a?.model ?? defaultModel,
    temperature: a?.temperature == null ? '' : String(a.temperature),
    topP: a?.top_p == null ? '' : String(a.top_p),
    parallelToolCalls: a?.parallel_tool_calls !== false,
    tools: JSON.stringify(a?.tools ?? [], null, 2),
    metadata: JSON.stringify(a?.metadata ?? {}, null, 2),
    knowledge: linkedBases(a),
  };
}

/** Ready values of the assistant editor; "Default" (empty) sends null and lets the model decide. */
export const TEMPERATURE_VALUES = ['0', '0.2', '0.5', '0.7', '1', '1.5', '2'];
export const TOP_P_VALUES = ['0.1', '0.5', '0.8', '0.9', '0.95', '1'];

export interface ParamOption {
  value: string;
  label: string;
}

/**
 * Options of a temperature or top P select: "Default", then the ready values. A current value equal
 * to one of them as a number takes its place with its own text; any other current value is added,
 * so saving never changes what is stored.
 */
export function paramOptions(values: string[], current: string): ParamOption[] {
  const typed = current.trim();
  const n = Number(typed);
  const matches = (v: string) => typed !== '' && Number.isFinite(n) && Number(v) === n;
  const options: ParamOption[] = [{ value: '', label: 'Default' }];
  for (const v of values) options.push(matches(v) ? { value: current, label: v } : { value: v, label: v });
  if (typed !== '' && !values.some(matches)) {
    const ready = options.slice(1);
    const at = Number.isFinite(n) ? ready.filter((o) => Number(o.value) < n).length + 1 : options.length;
    options.splice(at, 0, { value: current, label: current });
  }
  return options;
}

export type AssistantBodyResult =
  | { ok: true; body: Record<string, unknown> }
  | { ok: false; field: keyof AssistantForm; message: string };

/**
 * Body of POST /v1/assistants (or /{id}) from the editor. Only the JSON shape is checked here;
 * the backend validates the rest. Empty text and numbers are sent as null. response_format is
 * never sent, so an update keeps it; the knowledge bases are added by knowledgeBody.
 */
export function fromAssistantForm(form: AssistantForm): AssistantBodyResult {
  const text = (v: string) => (v.trim() === '' ? null : v);
  const number = (field: 'temperature' | 'topP'): number | null | undefined => {
    const v = form[field].trim();
    if (v === '') return null;
    const n = Number(v);
    return Number.isFinite(n) ? n : undefined;
  };
  const temperature = number('temperature');
  if (temperature === undefined) return { ok: false, field: 'temperature', message: 'temperature must be a number' };
  const topP = number('topP');
  if (topP === undefined) return { ok: false, field: 'topP', message: 'top_p must be a number' };

  let tools: unknown;
  try {
    tools = JSON.parse(form.tools.trim() || '[]');
  } catch (e) {
    return { ok: false, field: 'tools', message: `tools is not valid JSON: ${(e as Error).message}` };
  }
  if (!Array.isArray(tools)) return { ok: false, field: 'tools', message: 'tools must be a JSON array' };

  let metadata: unknown;
  try {
    metadata = JSON.parse(form.metadata.trim() || '{}');
  } catch (e) {
    return { ok: false, field: 'metadata', message: `metadata is not valid JSON: ${(e as Error).message}` };
  }
  if (metadata === null || typeof metadata !== 'object' || Array.isArray(metadata)) {
    return { ok: false, field: 'metadata', message: 'metadata must be a JSON object' };
  }

  return {
    ok: true,
    body: {
      name: text(form.name),
      description: text(form.description),
      model: form.model,
      temperature,
      top_p: topP,
      parallel_tool_calls: form.parallelToolCalls,
      tools,
      metadata,
    },
  };
}

/** Appends a piece of streamed text to the message `id`. */
export function applyDelta(messages: Message[], id: string, text: string): Message[] {
  return messages.map(m => (m.id === id ? { ...m, content: m.content + text } : m));
}

/**
 * Ends the streamed message `id` with the final reply: a `message` replaces its text and adds the
 * metadata; a `tool_call` drops it when no text came (the tool call is shown on its own).
 */
export function finishStream(messages: Message[], id: string, reply: any): Message[] {
  if (reply?.type === 'tool_call') {
    return messages.flatMap(m => (m.id !== id ? [m] : m.content ? [{ ...m, streaming: false }] : []));
  }
  return messages.map(m => (m.id === id
    ? { ...m, content: reply?.content ?? m.content, metadata: reply?.metadata, streaming: false, images: replyImages(reply),
        ...(reply?.incomplete_reason ? { incompleteReason: reply.incomplete_reason } : {}) }
    : m));
}

/** Images of a `message` reply (generated by internal tools), ready for <img src>; undefined when none. */
export function replyImages(reply: any): string[] | undefined {
  const images: string[] = Array.isArray(reply?.images) ? reply.images : [];
  return images.length ? images.map(mediaSrc) : undefined;
}

/** What to show under an answer that is not whole; null for the others. */
export function incompleteLabel(reason: string | undefined): string | null {
  if (reason === 'run_cancelled') return 'Stopped';
  return reason === 'max_completion_tokens' ? 'Cut: the answer reached the token limit (AGENT_LLM_MAX_TOKENS).' : null;
}

/** Marks the streamed message `id` as failed, keeping what was already shown; drops it when empty and there is no error to show. */
export function failStream(messages: Message[], id: string, error?: string): Message[] {
  return messages.flatMap(m => {
    if (m.id !== id) {
      return [m];
    }
    if (!error) {
      return m.content ? [{ ...m, streaming: false }] : [];
    }
    return [{ ...m, streaming: false, error }];
  });
}

/** Limits of the images of one message (the backend checks the same). */
export const IMAGE_TYPES = ['image/png', 'image/jpeg', 'image/webp', 'image/gif'];
export const MAX_IMAGE_BYTES = 5 * 1024 * 1024;
export const MAX_IMAGES = 4;

/** Why this file cannot be attached next to `attached` images, or null when it can. */
export function checkImage(file: { type: string; size: number }, attached: number): string | null {
  if (attached >= MAX_IMAGES) return `At most ${MAX_IMAGES} images per message.`;
  if (!IMAGE_TYPES.includes(file.type)) return 'Only PNG, JPEG, WebP and GIF images can be attached.';
  if (file.size > MAX_IMAGE_BYTES) return 'Each image must be at most 5 MB.';
  return null;
}

/** Base path of the backend behind the proxy (Vite in dev, nginx in the image), as in services/api.ts. */
const API_BASE = '/api';

/** History image → <img src>: a "/media/{id}" path goes through the proxy (which adds the key); data URLs stay. */
export function mediaSrc(url: string): string {
  return url.startsWith('/media/') ? `${API_BASE}${url}` : url;
}

/** GET /threads/{id}/history as chat messages. */
export function toMessages(history: any[]): Message[] {
  return history.map((h, idx) => ({
    id: `hist-${idx}`,
    role: h.role as MessageRole,
    content: h.content || h.prompt || '',
    images: h.images?.length ? h.images.map(mediaSrc) : undefined,
    files: h.files?.length ? h.files.map((f: MessageFile) => ({ ...f, url: f.url && mediaSrc(f.url) })) : undefined,
    ...(h.incomplete_reason ? { incompleteReason: h.incomplete_reason } : {}),
    timestamp: Date.now(), // Real backend should provide timestamp
    toolDetails: h.tool ? {
      toolName: h.tool,
      toolCallId: h.tool_call_id,
      toolInput: h.tool_input,
      toolOutput: h.tool_output
    } : undefined
  }));
}

/**
 * What is on the screen plus the messages another client (a channel, /v1) wrote to the thread. The history has
 * only texts, so the tool calls and metadata on the screen are kept. Returns `shown` itself when nothing is new.
 */
export function mergeHistory(shown: Message[], history: Message[]): Message[] {
  const isText = (m: Message) => (m.role === MessageRole.USER || m.role === MessageRole.ASSISTANT) && !m.error;
  let at = 0;
  let known = 0;
  while (known < history.length) {
    const next = shown.findIndex((m, i) => i >= at && m.role === history[known].role && m.content === history[known].content);
    if (next < 0) break;
    at = next + 1;
    known++;
  }
  if (known === history.length) return shown;
  // Texts the history does not have in this place: the screen diverged, so the history wins
  return shown.slice(at).some(isText) ? history : [...shown, ...history.slice(known)];
}
