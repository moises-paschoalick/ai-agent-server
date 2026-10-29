import { Thread, ToolDefinition } from '../types';

/** GET /threads answers only ids; the backend keeps no name or creation date for a thread. */
export function toThreads(ids: string[]): Thread[] {
  return ids.map((id) => ({ conversation_id: id, name: id, createdAt: 0 }));
}

/** GET /tools: system tools (kind "system") run on the server and are read-only in the UI. */
export function toTools(views: any[]): ToolDefinition[] {
  return views.map((t) => ({
    id: t.name,
    name: t.name,
    description: t.description ?? '',
    inputStructure: JSON.stringify(t.parameters ?? {}, null, 2),
    is_system: t.kind === 'system',
  }));
}

/** Options of the model selector: the listed models, plus the current one when it is not listed. */
export function modelOptions(models: string[], current: string): string[] {
  return current && !models.includes(current) ? [current, ...models] : models;
}
