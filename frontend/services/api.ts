// Every call goes to /api on this origin; the proxy (Vite in dev, nginx in the container)
// forwards it to the backend and adds the playground key. The browser only sees that key when
// the settings show it to be copied (getPlaygroundKey).
import { readSse } from './sse';
import type {
  AssistantProposal, AudioModels, UsageCosts, Channel, ChannelContact, ChannelContactPage, ChannelMessage, ChannelMessagePage, PlaygroundMessagePage, ApiRunPage, ApiCallList, ApiRunTimeline, FlowConnection, FlowConnectionTest,
  DbFilter, DbQueryResult, DbRows, DbStructure, DbTable, RunStep,
  FlowDraft, FlowExecution, FlowView, KnowledgeBase, KnowledgeDocument, KnowledgeMatch, KnowledgeStatus, McpChanges, McpServer, MessageFile, ModelInfo,
} from '../types';

/** env: set by an environment variable (read only here); stored: saved from the settings; none: no key. */
export interface ProviderKey {
  id: string;
  source: 'env' | 'stored' | 'none';
  masked_key: string | null;
}

/** GET /version: "dev" outside a Gradle build, built_at null when the build did not record it. */
export interface BackendVersion {
  version: string;
  built_at: string | null;
}

const BASE_URL = '/api';

const dbTablePath = (connectionId: string, schema: string) =>
  `/flow-connections/${encodeURIComponent(connectionId)}/schemas/${encodeURIComponent(schema)}/tables`;

/** Error answered by the backend, with its `error.message` when the body has one. */
export class ApiError extends Error {
  /** `param`: the field refused, when the backend says it. */
  constructor(public readonly status: number, message: string, public readonly param: string | null = null,
              /** What to review before trying again (409 `mcp_tools_changed`). */
              public readonly changes: McpChanges | null = null) {
    super(message);
    this.name = 'ApiError';
  }
}

async function send(path: string, init: { method?: string; body?: unknown; signal?: AbortSignal }): Promise<Response> {
  const hasBody = init.body !== undefined;
  const isForm = init.body instanceof FormData; // the browser writes its Content-Type, with the boundary
  try {
    return await fetch(`${BASE_URL}${path}`, {
      method: init.method ?? 'GET',
      headers: hasBody && !isForm ? { 'Content-Type': 'application/json' } : undefined,
      body: isForm ? (init.body as FormData) : hasBody ? JSON.stringify(init.body) : undefined,
      ...(init.signal ? { signal: init.signal } : {}),
    });
  } catch (e) {
    if ((e as any)?.name === 'AbortError') {
      throw e;
    }
    throw new ApiError(0, 'Backend unreachable. Is it running?');
  }
}

/**
 * Message of an error answer without `error.message`, such as the empty or HTML page of a proxy that
 * could not reach the backend: what probably happened, with the status.
 */
export function statusMessage(status: number): string {
  if (status === 500 || status === 502 || status === 503 || status === 504) {
    return `The backend did not answer (HTTP ${status}). Check that it is running and that the playground can reach it.`;
  }
  if (status === 401 || status === 403) {
    return `The backend refused the playground's API key (HTTP ${status}). Check that AGENT_PLAYGROUND_KEY is one of AGENT_API_KEYS.`;
  }
  if (status === 404) return 'Not found on the backend (HTTP 404). The backend may be an older version.';
  return `The backend answered HTTP ${status} without details.`;
}

/** nginx's answer when the login page is on and the session ended: the playground goes back to /login.html. */
export function isLoginRequired(status: number, json: any): boolean {
  return status === 401 && json?.error?.code === 'login_required';
}

async function readJson<T>(response: Response): Promise<T> {
  const text = await response.text();
  let json: any = undefined;
  try {
    json = text ? JSON.parse(text) : undefined;
  } catch {
    json = undefined;
  }
  if (!response.ok) {
    if (isLoginRequired(response.status, json)) window.location.assign('/login.html');
    throw new ApiError(response.status, json?.error?.message ?? statusMessage(response.status), json?.error?.param ?? null, json?.error?.changes ?? null);
  }
  return json as T;
}

async function request<T>(path: string, init: { method?: string; body?: unknown; signal?: AbortSignal } = {}): Promise<T> {
  return readJson<T>(await send(path, init));
}

/** An `error` event of a stream: the answer failed after some text was already shown. */
export class StreamError extends ApiError {
  constructor(public readonly code: string, message: string) {
    super(200, message);
    this.name = 'StreamError';
  }
}

/**
 * POST with `stream: true`: `onDelta` gets each piece of text as it arrives; resolves with the
 * final `message` or `tool_call` (the same object as without streaming). An `error` event
 * rejects with StreamError; an error before the stream, with ApiError, as usual. `signal`
 * aborts the request, and the backend stops generating.
 */
async function streamRequest(path: string, body: object, onDelta: (text: string) => void, signal?: AbortSignal): Promise<any> {
  const response = await send(path, { method: 'POST', body: { ...body, stream: true }, signal });
  if (!response.ok || !(response.headers.get('content-type') ?? '').startsWith('text/event-stream') || !response.body) {
    return readJson<any>(response);
  }
  let final: { event: string; data: any } | undefined;
  await readSse(response.body, (event) => {
    if (event.event === 'delta') {
      onDelta(event.data?.content ?? '');
    } else {
      final = event;
    }
  });
  if (!final) {
    throw new StreamError('server_error', 'The answer ended before it was complete.');
  }
  if (final.event === 'error') {
    throw new StreamError(final.data?.code ?? 'server_error', final.data?.message ?? 'The answer failed.');
  }
  return final.data;
}

/** Body of POST /chat; `extra` is what attachmentsBody makes of the images and files. */
function chatBody(conversation_id: string, prompt: string, assistantId: string | null | undefined, extra: Record<string, unknown>) {
  return {
    conversation_id,
    prompt,
    ...(assistantId ? { assistant_id: assistantId } : {}),
    ...extra,
  };
}

export const apiService = {
  createThread: () => request<{ conversation_id: string }>('/threads', { method: 'POST' }),

  getThreadSummaries: () => request<any[]>('/threads/summaries'),

  getThreadHistory: (threadId: string) =>
    request<{ role: string; content: string; images?: string[]; files?: MessageFile[]; incomplete_reason?: string | null }[]>(`/threads/${encodeURIComponent(threadId)}/history`),

  /** Stops the answer being given in the thread; the request that asked for it ends with the text so far. */
  stopThread: (threadId: string) =>
    request<{ run_id: string | null; stopped: boolean }>(`/threads/${encodeURIComponent(threadId)}/stop`, { method: 'POST' }),

  cancelRun: (threadId: string, runId: string) =>
    request<{ status: string }>(`/v1/threads/${encodeURIComponent(threadId)}/runs/${encodeURIComponent(runId)}/cancel`, { method: 'POST' }),

  deleteThread: (threadId: string) =>
    request<{ message: string }>(`/threads/${encodeURIComponent(threadId)}`, { method: 'DELETE' }),

  /** With an assistant, this message runs with its model, prompt and tools (as a /v1 run); the thread belongs to none. */
  sendMessage: (conversation_id: string, prompt: string, assistantId?: string | null, extra: Record<string, unknown> = {}, signal?: AbortSignal) =>
    request<any>('/chat', { method: 'POST', body: chatBody(conversation_id, prompt, assistantId, extra), signal }),

  sendToolResult: (conversation_id: string, tool_name: string, tool_output: string, tool_call_id?: string, signal?: AbortSignal) =>
    request<any>('/tools/result', {
      method: 'POST',
      signal,
      body: { conversation_id, tool_name, tool_output, ...(tool_call_id ? { tool_call_id } : {}) },
    }),

  /** sendMessage answered in pieces (see streamRequest). */
  sendMessageStream: (conversation_id: string, prompt: string, assistantId: string | null | undefined,
                      onDelta: (text: string) => void, signal?: AbortSignal, extra: Record<string, unknown> = {}) =>
    streamRequest('/chat', chatBody(conversation_id, prompt, assistantId, extra), onDelta, signal),

  /** sendToolResult answered in pieces (see streamRequest). */
  sendToolResultStream: (conversation_id: string, tool_name: string, tool_output: string, tool_call_id: string | undefined,
                         onDelta: (text: string) => void, signal?: AbortSignal) =>
    streamRequest('/tools/result', { conversation_id, tool_name, tool_output, ...(tool_call_id ? { tool_call_id } : {}) },
      onDelta, signal),

  getTools: () => request<any[]>('/tools'),

  /** Tool suggested from a description ({name, description, parameters}) by the model the server recommends; nothing is saved. */
  generateTool: (description: string) =>
    request<{ name: string; description: string; parameters: any }>('/tools/generate', {
      method: 'POST',
      body: { description },
    }),

  /** Instructions and tools proposed for a new assistant by the model the server recommends; nothing is saved. */
  generateAssistant: (name: string, description: string) =>
    request<AssistantProposal>('/assistants/generate', {
      method: 'POST',
      body: { name, description },
    }),

  registerTool: (toolDef: any) => request<any>('/tools', { method: 'POST', body: toolDef }),

  updateTool: (name: string, toolDef: any) =>
    request<any>(`/tools/${encodeURIComponent(name)}`, { method: 'PUT', body: toolDef }),

  deleteTool: (name: string) => request<any>(`/tools/${encodeURIComponent(name)}`, { method: 'DELETE' }),

  getSystemPrompt: () => request<{ system_prompt: string }>('/system-prompt'),

  updateSystemPrompt: (system_prompt: string) =>
    request<{ system_prompt: string }>('/system-prompt', { method: 'PUT', body: { system_prompt } }),

  /** GET /v1/models: favorites first, then the models discovered from the providers. */
  listModels: async (): Promise<ModelInfo[]> => (await request<{ data: ModelInfo[] }>('/v1/models')).data ?? [],

  /** GET /usage/costs: costs of the model calls; the last 30 days, or the whole thread with `thread_id`. */
  getUsageCosts: (params: { since?: string; until?: string; thread_id?: string } = {}) => {
    const query = new URLSearchParams(Object.entries(params).filter(([, v]) => v) as [string, string][]).toString();
    return request<UsageCosts>(`/usage/costs${query ? `?${query}` : ''}`);
  },

  /** GET /models/audio: curated transcription and speech models, recommended first. */
  listAudioModels: () => request<AudioModels>('/models/audio'),

  getCurrentModel: () => request<{ model: string }>('/model'),

  updateModel: (model: string) => request<{ model: string }>('/model', { method: 'PUT', body: { model } }),

  /** Every /v1 assistant, newest first: follows `after` while `has_more`. */
  listAssistants: async (): Promise<any[]> => {
    const all: any[] = [];
    let after: string | undefined;
    for (;;) {
      const page = await request<{ data: any[]; last_id: string | null; has_more: boolean }>(
        `/v1/assistants?limit=100&order=desc${after ? `&after=${encodeURIComponent(after)}` : ''}`,
      );
      all.push(...page.data);
      // Stops on a missing or repeated cursor too, so a wrong answer cannot loop forever
      if (!page.has_more || !page.last_id || page.last_id === after) {
        return all;
      }
      after = page.last_id;
    }
  },

  getAssistant: (id: string) => request<any>(`/v1/assistants/${encodeURIComponent(id)}`),

  createAssistant: (body: Record<string, unknown>) => request<any>('/v1/assistants', { method: 'POST', body }),

  /** Partial update: fields left out of the body keep their value. */
  updateAssistant: (id: string, body: Record<string, unknown>) =>
    request<any>(`/v1/assistants/${encodeURIComponent(id)}`, { method: 'POST', body }),

  deleteAssistant: (id: string) =>
    request<{ id: string; deleted: boolean }>(`/v1/assistants/${encodeURIComponent(id)}`, { method: 'DELETE' }),

  listChannels: () => request<Channel[]>('/channels'),

  createChannel: (body: Record<string, unknown>) => request<Channel>('/channels', { method: 'POST', body }),

  /** Partial update: fields left out of the body keep their value. */
  updateChannel: (id: string, body: Record<string, unknown>) =>
    request<Channel>(`/channels/${encodeURIComponent(id)}`, { method: 'POST', body }),

  deleteChannel: (id: string) => request<{ deleted: boolean }>(`/channels/${encodeURIComponent(id)}`, { method: 'DELETE' }),

  /** 409 when another integration uses the bot through a webhook, unless `replaceWebhook`. */
  activateChannel: (id: string, replaceWebhook = false) =>
    request<Channel>(`/channels/${encodeURIComponent(id)}/activate`, { method: 'POST', body: { replace_webhook: replaceWebhook } }),

  /** WhatsApp only: the previous verify token stops working. */
  newVerifyToken: (id: string) => request<Channel>(`/channels/${encodeURIComponent(id)}/verify-token`, { method: 'POST' }),

  deactivateChannel: (id: string) => request<Channel>(`/channels/${encodeURIComponent(id)}/deactivate`, { method: 'POST' }),

  /** The contact who wrote last first. */
  listChannelContacts: (id: string, after?: string) =>
    request<ChannelContactPage>(
      `/channels/${encodeURIComponent(id)}/contacts?limit=50${after ? `&after=${encodeURIComponent(after)}` : ''}`,
    ),

  /** Thread of the contact's next messages; null starts a new one. 409 when it has the conversation of someone else. */
  setContactThread: (id: string, contactId: string, threadId: string | null) =>
    request<ChannelContact>(`/channels/${encodeURIComponent(id)}/contacts/${encodeURIComponent(contactId)}`, {
      method: 'POST',
      body: { thread_id: threadId },
    }),

  /** Newest first. */
  /** `assistantId`: one assistant, 'none' for messages without one, undefined for all. */
  listPlaygroundMessages: (assistantId?: string, before?: string) => {
    const query = new URLSearchParams({ limit: '50' });
    if (assistantId) query.set('assistant_id', assistantId);
    if (before) query.set('before', before);
    return request<PlaygroundMessagePage>(`/playground/messages?${query}`);
  },

  /** Up to 20 messages older than `messageId`, newest first (the user messages a run answered along with it). */
  listMessagesBefore: (threadId: string, messageId: string) =>
    request<{ data: { id: string; role: string; content: { type: string; text?: { value: string } }[] }[] }>(
      `/v1/threads/${encodeURIComponent(threadId)}/messages?order=desc&limit=20&after=${encodeURIComponent(messageId)}`,
    ),

  /** The runs of programs (POST /chat with a client's key, and /v1), newest first; `caller`: the hash of one key. */
  listApiRuns: (assistantId?: string, caller?: string, before?: string) => {
    const query = new URLSearchParams({ limit: '50' });
    if (assistantId) query.set('assistant_id', assistantId);
    if (caller) query.set('caller', caller);
    if (before) query.set('before', before);
    return request<ApiRunPage>(`/api-runs?${query}`);
  },

  /** What the program did around an API run, oldest first. */
  listApiRunCalls: (runId: string) => request<ApiCallList>(`/api-runs/${encodeURIComponent(runId)}/calls`),

  /** The calls of the program around an API run and what the server did in it, on one axis. */
  getApiRunTimeline: (runId: string) => request<ApiRunTimeline>(`/api-runs/${encodeURIComponent(runId)}/timeline`),

  /** The key the proxy adds, to call the API from curl, scripts and the API docs. */
  getPlaygroundKey: () => request<{ key: string }>('/playground/api-key'),

  /** Whether the login page is on (FRONTEND_USER and FRONTEND_PASSWORD), and who is signed in. */
  getSession: () => request<{ login_required: boolean; user?: string }>('/playground/session'),

  /** Ends the session of the login page in this browser. */
  logout: () => request<{ signed_out: boolean }>('/playground/logout', { method: 'POST' }),

  /** The backend's version and build time (ISO 8601, UTC, or null). */
  getVersion: () => request<BackendVersion>('/version'),

  /** API keys of the LLM providers: where each comes from, shown only by its ends. */
  listProviderKeys: () => request<{ data: ProviderKey[] }>('/providers').then((r) => r.data),

  /** Saves the key encrypted on the server; it takes effect without a restart. */
  saveProviderKey: (id: string, apiKey: string) =>
    request<ProviderKey>(`/providers/${encodeURIComponent(id)}/key`, { method: 'PUT', body: { api_key: apiKey } }),

  removeProviderKey: (id: string) =>
    request<ProviderKey>(`/providers/${encodeURIComponent(id)}/key`, { method: 'DELETE' }),

  listChannelMessages: (id: string, after?: string) =>
    request<ChannelMessagePage>(
      `/channels/${encodeURIComponent(id)}/messages?limit=50${after ? `&after=${encodeURIComponent(after)}` : ''}`,
    ),

  cancelChannelMessage: (id: string, messageId: string) =>
    request<ChannelMessage>(`/channels/${encodeURIComponent(id)}/messages/${encodeURIComponent(messageId)}/cancel`, { method: 'POST' }),

  retryChannelMessage: (id: string, messageId: string) =>
    request<ChannelMessage>(`/channels/${encodeURIComponent(id)}/messages/${encodeURIComponent(messageId)}/retry`, { method: 'POST' }),

  /** Answers every tool call of a run in requires_action at once, as the backend requires. */
  submitToolOutputs: (threadId: string, runId: string, outputs: { tool_call_id: string; output: string }[]) =>
    request<any>(`/v1/threads/${encodeURIComponent(threadId)}/runs/${encodeURIComponent(runId)}/submit_tool_outputs`, {
      method: 'POST',
      body: { tool_outputs: outputs },
    }),

  /** 404 when the server runs with AGENT_FLOWS_ENABLED=false. */
  listFlows: async () => (await request<{ data: FlowView[] }>('/flows')).data ?? [],

  getFlow: (id: string) => request<FlowView>(`/flows/${encodeURIComponent(id)}`),

  createFlow: (draft: FlowDraft) => request<FlowView>('/flows', { method: 'POST', body: draft }),

  /** Saves the draft; the published version does not change. */
  updateFlow: (id: string, draft: FlowDraft) => request<FlowView>(`/flows/${encodeURIComponent(id)}`, { method: 'PUT', body: draft }),

  deleteFlow: (id: string) => request<{ deleted: boolean }>(`/flows/${encodeURIComponent(id)}`, { method: 'DELETE' }),

  publishFlow: (id: string) => request<FlowView>(`/flows/${encodeURIComponent(id)}/publish`, { method: 'POST' }),

  unpublishFlow: (id: string) => request<FlowView>(`/flows/${encodeURIComponent(id)}/unpublish`, { method: 'POST' }),

  /** Runs the draft with these arguments; the answer has the steps. */
  testFlow: (id: string, args: Record<string, unknown>) =>
    request<FlowExecution>(`/flows/${encodeURIComponent(id)}/test`, { method: 'POST', body: { arguments: args } }),

  /** Newest first, without the steps. */
  listFlowExecutions: async (id: string, onlyErrors = false) =>
    (await request<{ data: FlowExecution[] }>(`/flows/${encodeURIComponent(id)}/executions?limit=50${onlyErrors ? '&status=error' : ''}`)).data ?? [],

  /** What a run did, oldest first: the model calls and the tools, with arguments and results. */
  listRunSteps: async (threadId: string, runId: string) =>
    (await request<{ data: RunStep[] }>(`/v1/threads/${encodeURIComponent(threadId)}/runs/${encodeURIComponent(runId)}/steps?order=asc&limit=100`)).data ?? [],

  getFlowExecution: (id: string, executionId: string) =>
    request<FlowExecution>(`/flows/${encodeURIComponent(id)}/executions/${encodeURIComponent(executionId)}`),

  listFlowConnections: async () => (await request<{ data: FlowConnection[] }>('/flow-connections')).data ?? [],

  createFlowConnection: (body: Record<string, unknown>) => request<FlowConnection>('/flow-connections', { method: 'POST', body }),

  /** A secret left out keeps the saved one. */
  updateFlowConnection: (id: string, body: Record<string, unknown>) =>
    request<FlowConnection>(`/flow-connections/${encodeURIComponent(id)}`, { method: 'PUT', body }),

  deleteFlowConnection: (id: string) => request<{ deleted: boolean }>(`/flow-connections/${encodeURIComponent(id)}`, { method: 'DELETE' }),

  /** HTTP: GET of `path` on the base URL; Postgres: SELECT 1. */
  testFlowConnection: (id: string, path?: string) =>
    request<FlowConnectionTest>(`/flow-connections/${encodeURIComponent(id)}/test`, { method: 'POST', body: path ? { path } : {} }),
  /** Tests the form's settings before saving; {@code id}: the connection being edited, whose saved secret is used when the form leaves it empty. */
  testFlowConnectionDraft: (body: Record<string, unknown>, id?: string) =>
    request<FlowConnectionTest>(`/flow-connections/test${id ? `?id=${encodeURIComponent(id)}` : ''}`, { method: 'POST', body }),

  // MCP servers: 404 with AGENT_MCP_ENABLED=false
  listMcpServers: async () => (await request<{ data: McpServer[] }>('/mcp-servers')).data ?? [],

  createMcpServer: (body: Record<string, unknown>) => request<McpServer>('/mcp-servers', { method: 'POST', body }),

  updateMcpServer: (id: string, body: Record<string, unknown>) =>
    request<McpServer>(`/mcp-servers/${encodeURIComponent(id)}`, { method: 'PUT', body }),

  deleteMcpServer: (id: string) => request<{ deleted: boolean }>(`/mcp-servers/${encodeURIComponent(id)}`, { method: 'DELETE' }),

  checkMcpServer: (id: string) => request<McpChanges>(`/mcp-servers/${encodeURIComponent(id)}/check`, { method: 'POST' }),

  refreshMcpServer: (id: string, digest: string) =>
    request<McpServer>(`/mcp-servers/${encodeURIComponent(id)}/refresh`, { method: 'POST', body: { digest } }),

  // Knowledge bases: every route but the status answers 400 when they are not available
  getKnowledgeStatus: () => request<KnowledgeStatus>('/knowledge-bases/status'),

  listKnowledgeBases: async () => (await request<{ data: KnowledgeBase[] }>('/knowledge-bases')).data ?? [],

  createKnowledgeBase: (body: { name: string; description: string; embedding_model?: string }) =>
    request<KnowledgeBase>('/knowledge-bases', { method: 'POST', body }),

  updateKnowledgeBase: (id: string, body: { name: string; description: string }) =>
    request<KnowledgeBase>(`/knowledge-bases/${encodeURIComponent(id)}`, { method: 'PATCH', body }),

  deleteKnowledgeBase: (id: string) => request<{ deleted: boolean }>(`/knowledge-bases/${encodeURIComponent(id)}`, { method: 'DELETE' }),

  listDocuments: async (baseId: string) =>
    (await request<{ data: KnowledgeDocument[] }>(`/knowledge-bases/${encodeURIComponent(baseId)}/documents`)).data ?? [],

  uploadDocument: (baseId: string, file: File) => {
    const form = new FormData();
    form.append('file', file);
    return request<KnowledgeDocument>(`/knowledge-bases/${encodeURIComponent(baseId)}/documents`, { method: 'POST', body: form });
  },

  pasteDocument: (baseId: string, name: string, text: string) =>
    request<KnowledgeDocument>(`/knowledge-bases/${encodeURIComponent(baseId)}/documents`, { method: 'POST', body: { name, text } }),

  /** An empty language is the video's own. */
  addYoutubeVideo: (baseId: string, url: string, language: string) =>
    request<KnowledgeDocument>(`/knowledge-bases/${encodeURIComponent(baseId)}/documents`,
      { method: 'POST', body: { youtube_url: url, ...(language ? { language } : {}) } }),

  retryDocument: (baseId: string, id: string) =>
    request<KnowledgeDocument>(`/knowledge-bases/${encodeURIComponent(baseId)}/documents/${encodeURIComponent(id)}/retry`, { method: 'POST' }),

  deleteDocument: (baseId: string, id: string) =>
    request<{ deleted: boolean }>(`/knowledge-bases/${encodeURIComponent(baseId)}/documents/${encodeURIComponent(id)}`, { method: 'DELETE' }),

  /** A base is a vector store of /v1, with the same id. */
  searchKnowledge: async (baseId: string, query: string) =>
    (await request<{ data: KnowledgeMatch[] }>(`/v1/vector_stores/${encodeURIComponent(baseId)}/search`, { method: 'POST', body: { query } })).data ?? [],

  // Table viewer: read-only, on a postgres connection
  listDbSchemas: async (connectionId: string) =>
    (await request<{ data: { name: string }[] }>(`/flow-connections/${encodeURIComponent(connectionId)}/schemas`)).data.map((s) => s.name),

  listDbTables: async (connectionId: string, schema: string) =>
    (await request<{ data: DbTable[] }>(`${dbTablePath(connectionId, schema)}`)).data,

  getDbTable: (connectionId: string, schema: string, table: string) =>
    request<DbStructure>(`${dbTablePath(connectionId, schema)}/${encodeURIComponent(table)}`),

  listDbRows: (connectionId: string, schema: string, table: string,
               page: { limit: number; offset: number; order_by?: string; direction?: 'asc' | 'desc'; filters: DbFilter[] }) =>
    request<DbRows>(`${dbTablePath(connectionId, schema)}/${encodeURIComponent(table)}/rows`, { method: 'POST', body: page }),

  countDbRows: async (connectionId: string, schema: string, table: string, filters: DbFilter[]) =>
    (await request<{ count: number }>(`${dbTablePath(connectionId, schema)}/${encodeURIComponent(table)}/count`,
      { method: 'POST', body: { filters } })).count,

  /** `params`: values of the :name parameters, sent as parameters like the Postgres node does (Run in its panel). */
  runDbQuery: (connectionId: string, sql: string, params?: Record<string, string>) =>
    request<DbQueryResult>(`/flow-connections/${encodeURIComponent(connectionId)}/query`,
      { method: 'POST', body: params && Object.keys(params).length ? { sql, params } : { sql } }),
};
