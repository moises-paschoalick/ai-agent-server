import { describe, expect, it } from 'vitest';
import { anyProviderKey, PROVIDERS } from './ProvidersPanel';

describe('ProvidersPanel', () => {
  it('counts a key from the environment or saved here, never a missing one', () => {
    expect(anyProviderKey([])).toBe(false);
    expect(anyProviderKey([{ id: 'openai', source: 'none', masked_key: null }])).toBe(false);
    expect(anyProviderKey([{ id: 'openai', source: 'env', masked_key: 'sk-proj…AAAA' }])).toBe(true);
    expect(anyProviderKey([
      { id: 'openai', source: 'none', masked_key: null },
      { id: 'anthropic', source: 'stored', masked_key: 'sk-ant-…BBBB' },
    ])).toBe(true);
  });

  it('shows OpenAI, Anthropic and OpenRouter, with the variable that overrides each one', () => {
    expect(PROVIDERS.map((p) => p.id)).toEqual(['openai', 'anthropic', 'openrouter']);
    expect(PROVIDERS.map((p) => p.env)).toEqual(['OPENAI_API_KEY', 'ANTHROPIC_API_KEY', 'OPENROUTER_API_KEY']);
    PROVIDERS.forEach((p) => expect(p.keysUrl).toMatch(/^https:\/\//));
  });
});
