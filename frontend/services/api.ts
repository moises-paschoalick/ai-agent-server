
const BASE_URL = 'http://localhost:5000';

export const apiService = {
  async createThread(): Promise<{ conversation_id: string }> {
    const response = await fetch(`${BASE_URL}/threads`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
    });
    if (!response.ok) throw new Error('Failed to create thread');
    return response.json();
  },

  async registerTool(toolDef: any): Promise<any> {
    const response = await fetch(`${BASE_URL}/tools`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(toolDef),
    });
    if (!response.ok) throw new Error('Failed to register tool');
    return response.json();
  },

  async updateTool(name: string, toolDef: any): Promise<any> {
    const response = await fetch(`${BASE_URL}/tools/${name}`, {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(toolDef),
    });
    if (!response.ok) throw new Error('Failed to update tool');
    return response.json();
  },

  async getTools(): Promise<any[]> {
    const response = await fetch(`${BASE_URL}/tools`, {
      method: 'GET',
    });
    if (!response.ok) throw new Error('Failed to fetch tools');
    return response.json();
  },

  async deleteTool(name: string): Promise<any> {
    const response = await fetch(`${BASE_URL}/tools/${name}`, {
      method: 'DELETE',
    });
    if (!response.ok) throw new Error('Failed to delete tool');
    return response.json();
  },

  async sendMessage(conversation_id: string, prompt: string): Promise<any> {
    const response = await fetch(`${BASE_URL}/chat`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ conversation_id, prompt }),
    });
    if (!response.ok) throw new Error('Failed to send message');
    return response.json();
  },

  async sendToolResult(conversation_id: string, tool_name: string, tool_output: string): Promise<any> {
    const response = await fetch(`${BASE_URL}/tools/result`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ conversation_id, tool_name, tool_output }),
    });
    if (!response.ok) throw new Error('Failed to send tool result');
    return response.json();
  },

  async getThreadHistory(thread_id: string): Promise<any[]> {
    const response = await fetch(`${BASE_URL}/threads/${thread_id}/history`, {
      method: 'GET',
      headers: { 'Content-Type': 'application/json' },
    });
    if (!response.ok) throw new Error('Failed to fetch thread history');
    return response.json();
  },

  async deleteThread(threadId: string): Promise<any> {
    const response = await fetch(`${BASE_URL}/threads/${threadId}`, {
      method: 'DELETE',
    });
    if (!response.ok) throw new Error('Failed to delete thread');
    try {
      return await response.json();
    } catch {
      return {}; // Handle 204 or empty response
    }
  },

  async getThreads(): Promise<any[]> {
    const response = await fetch(`${BASE_URL}/threads`, {
      method: 'GET',
      headers: { 'Content-Type': 'application/json' },
    });
    if (!response.ok) throw new Error('Failed to fetch threads');
    return response.json();
  },

  async getSystemPrompt(): Promise<{ system_prompt: string }> {
    const response = await fetch(`${BASE_URL}/system-prompt`, {
      method: 'GET',
    });
    if (!response.ok) throw new Error('Failed to fetch system prompt');
    return response.json();
  },

  async updateSystemPrompt(system_prompt: string): Promise<any> {
    const response = await fetch(`${BASE_URL}/system-prompt`, {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ system_prompt }),
    });
    if (!response.ok) throw new Error('Failed to update system prompt');
    return response.json();
  },

  async getModels(): Promise<string[]> {
    const response = await fetch(`${BASE_URL}/models`, { method: 'GET' });
    if (!response.ok) throw new Error('Failed to fetch models');
    return response.json();
  },

  async getCurrentModel(): Promise<{ model: string }> {
    const response = await fetch(`${BASE_URL}/model`, { method: 'GET' });
    if (!response.ok) throw new Error('Failed to fetch current model');
    return response.json();
  },

  async updateModel(model: string): Promise<any> {
    const response = await fetch(`${BASE_URL}/model`, {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ model }),
    });
    if (!response.ok) throw new Error('Failed to update model');
    return response.json();
  }
};
