import { describe, expect, it } from 'vitest';
import type { KnowledgeBase, KnowledgeDocument, KnowledgeStatus } from '../types';
import { canPasteInstead, cannotLink, chunksOf, deleteWarning, documentDetail, isYoutubeLink, knowledgeBody, limitNotice, linkedBases,
  pageRanges, searches, sortFiles, withFileSearch } from './knowledge';
import { withoutFunction } from './flows';
import { appendTool, fromAssistantForm, toAssistantForm, toAssistantToolDefinitions, toggleSystemTool } from './mappers';

const base = (id: string, extra: Partial<KnowledgeBase> = {}): KnowledgeBase => ({
  id, name: id, description: null, embedding_model: 'openai:small', created_at: 0,
  documents: { total: 2, completed: 2, in_progress: 0, failed: 0 }, chunks: 100, assistants: [], ...extra,
});
const status: KnowledgeStatus = { available: true, reason: null, default_embedding_model: null, embedding_models: [], max_chunks_per_assistant: 40000, youtube_available: true };
const SEARCH = { type: 'file_search', file_search: { max_num_results: 8 } };
const FUNCTION = { type: 'function', function: { name: 'get_order' } };
const assistant = { id: 'asst_1', name: 'Loja', model: 'm', tools: [SEARCH, FUNCTION], tool_resources: { file_search: { vector_store_ids: ['a', 'b'] } } };

describe('files', () => {
  it('sends the accepted types and names the others', () => {
    const big = new File([], 'grande.pdf');
    Object.defineProperty(big, 'size', { value: 21 * 1024 * 1024 });
    const { accepted, refused } = sortFiles([new File(['a'], 'a.PDF'), new File(['b'], 'b.md'), new File(['c'], 'c.docx'), big]);
    expect(accepted.map((f) => f.name)).toEqual(['a.PDF', 'b.md']);
    expect(refused.map((r) => r.name)).toEqual(['c.docx', 'grande.pdf']);
    expect(refused[0].reason).toContain('PDF, TXT or Markdown');
    expect(refused[1].reason).toContain('20 MB');
  });
});

describe('file_search is kept by every change of the tools', () => {
  const json = JSON.stringify(assistant.tools);

  it('when a tool is removed, added, generated or shown', () => {
    expect(withoutFunction(assistant.tools, 'get_order')).toEqual([SEARCH]);
    expect(JSON.parse(toggleSystemTool(json, 'calculate', true))).toContainEqual(SEARCH);
    expect(JSON.parse(toggleSystemTool(json, 'get_order', false))).toEqual([SEARCH]);
    const added = appendTool(json, JSON.stringify({ type: 'function', function: { name: 'x' } }));
    expect(JSON.parse((added as { tools: string }).tools)).toContainEqual(SEARCH);
    expect(toAssistantToolDefinitions(assistant.tools).map((t) => t.name)).toEqual(['get_order']);
  });

  it('when the editor saves other fields, without touching the bases', () => {
    const form = { ...toAssistantForm(assistant), name: 'Outra' };
    const result = fromAssistantForm(form);
    expect(result.ok && result.body.tools).toEqual(assistant.tools);
    expect(knowledgeBody(form.knowledge, assistant)).toEqual({});
  });
});

describe('bases of an assistant', () => {
  it('are read, changed and unlinked', () => {
    expect(linkedBases(assistant)).toEqual(['a', 'b']);
    expect(linkedBases({ tool_resources: {} })).toEqual([]);
    expect(knowledgeBody(['a'], assistant)).toEqual({ tool_resources: { file_search: { vector_store_ids: ['a'] } } });
    expect(knowledgeBody([], assistant)).toEqual({ tool_resources: { file_search: { vector_store_ids: [] } } });
    expect(knowledgeBody(['a'], null)).toEqual({ tool_resources: { file_search: { vector_store_ids: ['a'] } } });
  });

  it('turn file_search on once and off, and leave invalid JSON alone', () => {
    const on = withFileSearch('[]', true);
    expect(JSON.parse(on)).toEqual([{ type: 'file_search' }]);
    expect(withFileSearch(on, true)).toBe(on);
    expect(JSON.parse(withFileSearch(JSON.stringify(assistant.tools), false))).toEqual([FUNCTION]);
    expect(withFileSearch('[', true)).toBe('[');
    expect(searches('[')).toBeNull();
  });

  it('must have one embedding model, and at most 10', () => {
    const bases = [base('a'), base('b'), base('c', { embedding_model: 'gemini:x' })];
    expect(cannotLink(bases[1], bases, ['a'])).toBeNull();
    expect(cannotLink(bases[2], bases, ['a'])).toContain('gemini:x');
    expect(cannotLink(bases[2], bases, ['c', 'a'])).toBeNull();
    expect(cannotLink(bases[1], bases, Array(10).fill('x'))).toContain('10');
  });

  it('warn over the limit of chunks', () => {
    const bases = [base('a', { chunks: 25000 }), base('b', { chunks: 15300 }), base('c')];
    expect(chunksOf(bases, ['a', 'b'])).toBe(40300);
    expect(limitNotice(40300, status)).toContain('40,300 of 40,000');
    expect(limitNotice(40000, status)).toBeNull();
  });

  it('are named when a base is deleted', () => {
    expect(deleteWarning(base('a', { assistants: [{ id: 'asst_1', name: 'Loja', chunks: 1, over_limit: false }] }))).toContain('Loja');
    expect(deleteWarning(base('a'))).toContain('No assistant uses it');
  });
});

describe('pageRanges', () => {
  it('puts the pages in a row together', () => {
    expect(pageRanges([1, 3, 4, 5, 24])).toBe('1, 3–5, 24');
    expect(pageRanges([7])).toBe('7');
    expect(pageRanges([])).toBe('');
  });
});

describe('YouTube videos', () => {
  const video = (extra: Partial<KnowledgeDocument>): KnowledgeDocument => ({
    id: 'file-1', name: 'YouTube n1nBkfJDyZA', mime_type: 'text/plain', size: 0, status: 'in_progress', error_code: null, error: null,
    source_url: 'https://www.youtube.com/watch?v=n1nBkfJDyZA', skipped_pages: 0, chunks: 0, tokens: 0, created_at: 0, ...extra,
  });

  it('only links of YouTube are sent', () => {
    for (const link of ['https://www.youtube.com/watch?v=n1nBkfJDyZA', ' youtu.be/n1nBkfJDyZA ', 'https://m.youtube.com/shorts/n1nBkfJDyZA']) {
      expect(isYoutubeLink(link)).toBe(true);
    }
    for (const link of ['', 'https://', 'https://vimeo.com/1', 'https://youtube.com.exemplo.com/watch?v=n1nBkfJDyZA', 'https://youtube.com/a b']) {
      expect(isYoutubeLink(link)).toBe(false);
    }
  });

  it('show that the captions are coming, and then the size', () => {
    expect(documentDetail(video({}))).toBe('YouTube · getting the captions');
    expect(documentDetail(video({ status: 'failed' }))).toBe('YouTube');
    expect(documentDetail(video({ status: 'completed', size: 2048, chunks: 1, tokens: 1500 }))).toBe('YouTube · 2 KB · 1 chunk · 1,500 tokens');
    expect(documentDetail(video({ source_url: null, size: 10 }))).toBe('10 B');
  });

  it('offer Paste text only when there are no captions', () => {
    expect(canPasteInstead(video({ status: 'failed', error_code: 'transcript_unavailable' }))).toBe(true);
    expect(canPasteInstead(video({ status: 'failed', error_code: 'apify_no_credit' }))).toBe(false);
    expect(canPasteInstead(video({}))).toBe(false);
  });
});
