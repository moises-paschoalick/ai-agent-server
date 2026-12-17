import { describe, expect, it } from 'vitest';
import { onboardingBody, toolOrigin, withoutTool, DESCRIPTION_LIMIT } from './onboarding';
import { toAssistantForm } from './mappers';
import { AssistantProposal } from '../types';

const proposal: AssistantProposal = {
  instructions: 'Você é o atendente.',
  tools: [
    { type: 'function', function: { name: 'consultar_pedido_loja', description: 'Pedido', parameters: { type: 'object', properties: {} } } },
    { type: 'function', function: { name: 'calculate' } },
    { type: 'function', function: { name: 'get_weather', description: 'Tempo', parameters: { type: 'object', properties: {} } } },
  ],
};

describe('assistant onboarding', () => {
  const form = { ...toAssistantForm(null, 'openai:gpt-5.4-mini'), name: 'Atendente', description: 'responde sobre pedidos' };

  it('creates with the instructions and tools of the proposal', () => {
    expect(onboardingBody(form, proposal)).toEqual({
      ok: true,
      body: {
        name: 'Atendente', description: 'responde sobre pedidos', model: 'openai:gpt-5.4-mini', temperature: null, top_p: null,
        parallel_tool_calls: true, tools: proposal.tools, metadata: {}, instructions: 'Você é o atendente.',
      },
    });
  });

  it('starts blank without instructions nor tools', () => {
    const result = onboardingBody(form, null);
    expect(result.ok && result.body).toMatchObject({ instructions: null, tools: [] });
  });

  it('cuts the description, needs a name and checks the metadata', () => {
    const long = onboardingBody({ ...form, description: 'a'.repeat(DESCRIPTION_LIMIT + 50) }, null);
    expect(long.ok && (long.body.description as string).length).toBe(DESCRIPTION_LIMIT);
    expect(onboardingBody({ ...form, name: ' ' }, null)).toMatchObject({ ok: false, field: 'name' });
    expect(onboardingBody({ ...form, metadata: '[' }, proposal)).toMatchObject({ ok: false, field: 'metadata' });
  });

  it('tells where each tool comes from and takes one out', () => {
    expect(toolOrigin('consultar_pedido_loja', ['calculate'], ['consultar_pedido_loja'])).toBe('flow');
    expect(toolOrigin('calculate', ['calculate'], [])).toBe('system');
    expect(toolOrigin('get_weather', ['calculate'], [])).toBe('new');
    expect(withoutTool(proposal, 'calculate').tools.map((t) => t.function.name)).toEqual(['consultar_pedido_loja', 'get_weather']);
  });
});
