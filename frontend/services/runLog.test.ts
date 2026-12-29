import { afterEach, describe, expect, it, vi } from 'vitest';
import type { RunStep } from '../types';
import { duration, readable, runSummary, toolFailure } from './runLog';
import { apiService } from './api';

afterEach(() => vi.unstubAllGlobals());

const step = (patch: Partial<RunStep>): RunStep => ({ id: 's', created_at: 1, type: 'tool_calls', status: 'completed', step_details: { type: 'tool_calls' }, ...patch });

describe('run log', () => {
  it('adds up the model calls, the tokens and the tools', () => {
    const summary = runSummary([
      step({ model: 'gpt', latency_ms: 800, usage: { prompt_tokens: 100, completion_tokens: 20, total_tokens: 120 },
        step_details: { type: 'tool_calls', tool_calls: [
          { id: 'c1', type: 'function', function: { name: 'a', arguments: '{}' }, duration_ms: 40 },
          { id: 'c2', type: 'function', function: { name: 'b', arguments: '{}' } },
        ] } }),
      step({ type: 'message_creation', latency_ms: 600, usage: { prompt_tokens: 150, completion_tokens: 50, total_tokens: 200 } }),
    ]);
    expect(summary).toEqual({ model: 'gpt', modelCalls: 2, modelMs: 1400, toolMs: 40, tokens: 320, tools: 2 });
  });

  it('indents JSON and leaves other text as it is', () => {
    expect(readable('{"id":"A1"}')).toBe('{\n  "id": "A1"\n}');
    expect(readable('12:00')).toBe('12:00');
    expect(readable(undefined)).toBe('');
  });

  it('writes short and long durations', () => {
    expect(duration(820)).toBe('820 ms');
    expect(duration(1400)).toBe('1.4 s');
  });

  it('says why a tool of an MCP server or a flow failed', () => {
    const tool = { id: 'c1', type: 'function' as const, function: { name: 'exa__search', arguments: '{}' } };
    const mcp = { server_id: 'mcps_1', server_label: 'exa' };
    expect(toolFailure({ ...tool, kind: 'mcp', mcp })).toBeNull();
    expect(toolFailure({ ...tool, kind: 'mcp', mcp: { ...mcp, error_code: 'mcp_timeout' } })).toBe('did not answer in time');
    expect(toolFailure({ ...tool, kind: 'mcp', mcp: { ...mcp, error_code: 'mcp_other' } })).toBe('mcp_other');
    expect(toolFailure({ ...tool, flow_execution: { flow_id: 'f', id: 'x', status: 'limit', duration_ms: 1 } })).toBe('limit');
    expect(toolFailure(tool)).toBeNull();
  });

  it('asks the steps oldest first', async () => {
    const fetchMock = vi.fn().mockResolvedValue(new Response(JSON.stringify({ object: 'list', data: [] }), { status: 200 }));
    vi.stubGlobal('fetch', fetchMock);
    expect(await apiService.listRunSteps('thread_1', 'run_1')).toEqual([]);
    expect(fetchMock.mock.calls[0][0]).toBe('/api/v1/threads/thread_1/runs/run_1/steps?order=asc&limit=100');
  });
});
