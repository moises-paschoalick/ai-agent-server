import { describe, expect, it } from 'vitest';
import { modelOptions, toThreads, toTools } from './mappers';

describe('mappers', () => {
  it('threads come as plain ids', () => {
    expect(toThreads(['thread_a', 'thread_b'])).toEqual([
      { conversation_id: 'thread_a', name: 'thread_a', createdAt: 0 },
      { conversation_id: 'thread_b', name: 'thread_b', createdAt: 0 },
    ]);
  });

  it('system tools are recognized by kind', () => {
    const tools = toTools([
      { name: 'get_current_datetime', description: 'Now', parameters: { type: 'object' }, strict: false, kind: 'system' },
      { name: 'get_order_status', description: null, parameters: null, strict: false, kind: 'dynamic' },
    ]);

    expect(tools[0]).toMatchObject({ id: 'get_current_datetime', is_system: true });
    expect(JSON.parse(tools[0].inputStructure)).toEqual({ type: 'object' });
    expect(tools[1]).toMatchObject({ name: 'get_order_status', description: '', is_system: false, inputStructure: '{}' });
  });

  it('the current model is offered even when it is not listed', () => {
    expect(modelOptions(['openai:gpt-5.4-mini', 'fast'], 'fast')).toEqual(['openai:gpt-5.4-mini', 'fast']);
    expect(modelOptions(['openai:gpt-5.4-mini'], 'stub:other')).toEqual(['stub:other', 'openai:gpt-5.4-mini']);
    expect(modelOptions(['openai:gpt-5.4-mini'], '')).toEqual(['openai:gpt-5.4-mini']);
  });
});
