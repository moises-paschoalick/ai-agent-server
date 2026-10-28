// Every call goes to /api on this origin; the proxy (Vite in dev, nginx in the container)
// forwards it to the backend and adds the API key, which never reaches the browser.
const BASE_URL = '/api';

/** Error answered by the backend, with its `error.message` when the body has one. */
export class ApiError extends Error {
  constructor(public readonly status: number, message: string) {
    super(message);
    this.name = 'ApiError';
  }
}

async function request<T>(path: string, init: { method?: string; body?: unknown } = {}): Promise<T> {
  const hasBody = init.body !== undefined;
  let response: Response;
  try {
    response = await fetch(`${BASE_URL}${path}`, {
      method: init.method ?? 'GET',
      headers: hasBody ? { 'Content-Type': 'application/json' } : undefined,
      body: hasBody ? JSON.stringify(init.body) : undefined,
    });
  } catch {
    throw new ApiError(0, 'Backend unreachable. Is it running?');
  }
  const text = await response.text();
  let json: any = undefined;
  try {
    json = text ? JSON.parse(text) : undefined;
  } catch {
    json = undefined;
  }
  if (!response.ok) {
    throw new ApiError(response.status, json?.error?.message ?? `HTTP ${response.status}`);
  }
  return json as T;
}

export const apiService = {
  createThread: () => request<{ conversation_id: string }>('/threads', { method: 'POST' }),

  getThreadSummaries: () => request<any[]>('/threads/summaries'),

  getThreadHistory: (threadId: string) =>
    request<{ role: string; content: string }[]>(`/threads/${encodeURIComponent(threadId)}/history`),

  deleteThread: (threadId: string) =>
    request<{ message: string }>(`/threads/${encodeURIComponent(threadId)}`, { method: 'DELETE' }),

  /** With an assistant, this message runs with its model, prompt and tools (as a /v1 run); the thread belongs to none. */
  sendMessage: (conversation_id: string, prompt: string, assistantId?: string | null) =>
    request<any>('/chat', {
      method: 'POST',
      body: { conversation_id, prompt, ...(assistantId ? { assistant_id: assistantId } : {}) },
    }),

  sendToolResult: (conversation_id: string, tool_name: string, tool_output: string, tool_call_id?: string) =>
    request<any>('/tools/result', {
      method: 'POST',
      body: { conversation_id, tool_name, tool_output, ...(tool_call_id ? { tool_call_id } : {}) },
    }),

  getTools: () => request<any[]>('/tools'),

  /** Tool suggested by the model from a description ({name, description, parameters}); nothing is saved. */
  generateTool: (description: string, model?: string | null) =>
    request<{ name: string; description: string; parameters: any }>('/tools/generate', {
      method: 'POST',
      body: { description, ...(model ? { model } : {}) },
    }),

  registerTool: (toolDef: any) => request<any>('/tools', { method: 'POST', body: toolDef }),

  updateTool: (name: string, toolDef: any) =>
    request<any>(`/tools/${encodeURIComponent(name)}`, { method: 'PUT', body: toolDef }),

  deleteTool: (name: string) => request<any>(`/tools/${encodeURIComponent(name)}`, { method: 'DELETE' }),

  getSystemPrompt: () => request<{ system_prompt: string }>('/system-prompt'),

  updateSystemPrompt: (system_prompt: string) =>
    request<{ system_prompt: string }>('/system-prompt', { method: 'PUT', body: { system_prompt } }),

  getModels: () => request<string[]>('/models'),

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
};
