import type { KnowledgeBase, KnowledgeDocument, KnowledgeStatus } from '../types';

export const MAX_FILE_BYTES = 20 * 1024 * 1024;
export const ACCEPTED_FILES = '.pdf,.txt,.md,.markdown';
export const ACCEPTED_LABEL = 'PDF, TXT or Markdown, up to 20 MB';

/** Files that can be sent, and the others with the reason. The server checks the content again. */
export function sortFiles(files: File[]): { accepted: File[]; refused: { name: string; reason: string }[] } {
  const accepted: File[] = [];
  const refused: { name: string; reason: string }[] = [];
  for (const file of files) {
    const extension = file.name.includes('.') ? file.name.slice(file.name.lastIndexOf('.')).toLowerCase() : '';
    if (!ACCEPTED_FILES.split(',').includes(extension)) refused.push({ name: file.name, reason: `not accepted. Send ${ACCEPTED_LABEL}.` });
    else if (file.size > MAX_FILE_BYTES) refused.push({ name: file.name, reason: 'larger than 20 MB, the limit.' });
    else accepted.push(file);
  }
  return { accepted, refused };
}

export const isIndexing = (documents: KnowledgeDocument[]) => documents.some((d) => d.status === 'in_progress');

const isFileSearch = (tool: any) => tool?.type === 'file_search';

/** The bases linked to a /v1 assistant. */
export const linkedBases = (assistant: any | null): string[] => assistant?.tool_resources?.file_search?.vector_store_ids ?? [];

/** Whether the tools JSON of the editor has file_search; null when it is not a valid list. */
export function searches(toolsJson: string): boolean | null {
  try {
    const tools = JSON.parse(toolsJson.trim() || '[]');
    return Array.isArray(tools) ? tools.some(isFileSearch) : null;
  } catch {
    return null;
  }
}

/** Puts file_search in the tools JSON, or takes it out, keeping the options and the other tools. */
export function withFileSearch(toolsJson: string, on: boolean): string {
  const has = searches(toolsJson);
  if (has === null || has === on) return toolsJson;
  const tools = JSON.parse(toolsJson.trim() || '[]');
  return JSON.stringify(on ? [...tools, { type: 'file_search' }] : tools.filter((t: any) => !isFileSearch(t)), null, 2);
}

/** `tool_resources` for the update of an assistant; empty when the bases did not change, so they stay as they are. */
export function knowledgeBody(chosen: string[], assistant: any | null): Record<string, unknown> {
  const current = linkedBases(assistant);
  const same = chosen.length === current.length && chosen.every((id) => current.includes(id));
  return same ? {} : { tool_resources: { file_search: { vector_store_ids: chosen } } };
}

export const chunksOf = (bases: KnowledgeBase[], chosen: string[]) =>
  bases.filter((b) => chosen.includes(b.id)).reduce((sum, b) => sum + b.chunks, 0);

/** Why a base cannot be ticked with the ones already chosen; null when it can. */
export function cannotLink(base: KnowledgeBase, bases: KnowledgeBase[], chosen: string[]): string | null {
  if (chosen.includes(base.id)) return null;
  if (chosen.length >= 10) return 'An assistant can have at most 10 bases.';
  const model = bases.find((b) => chosen.includes(b.id))?.embedding_model;
  return model && model !== base.embedding_model ? `Uses another embedding model (${base.embedding_model}); the chosen ones use ${model}.` : null;
}

const number = (n: number) => n.toLocaleString('en-US');

/** "40,300 of 40,000 chunks ..." when over the limit, else null. */
export function limitNotice(chunks: number, status: KnowledgeStatus | null): string | null {
  const max = status?.max_chunks_per_assistant;
  return max && chunks > max ? `${number(chunks)} of ${number(max)} chunks: everything is still searched, but the search may be slow.` : null;
}

/** What the confirmation of deleting a base says. */
export function deleteWarning(base: KnowledgeBase): string {
  const names = base.assistants.map((a) => a.name || a.id);
  const lost = names.length ? ` ${names.join(', ')} will no longer search it.` : ' No assistant uses it.';
  return `The base and its ${base.documents.total} document${base.documents.total === 1 ? '' : 's'} will be deleted.${lost}`;
}

/** "1, 3–4, 6": the numbers, with the ones in a row together. */
export function pageRanges(pages: number[]): string {
  const ranges: [number, number][] = [];
  for (const page of pages) {
    const last = ranges[ranges.length - 1];
    if (last && page === last[1] + 1) last[1] = page;
    else ranges.push([page, page]);
  }
  return ranges.map(([from, to]) => (from === to ? `${from}` : `${from}–${to}`)).join(', ');
}

export function fileSize(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${Math.round(bytes / 1024)} KB`;
  return `${(bytes / 1024 / 1024).toFixed(1)} MB`;
}

/** Only what looks like a link of YouTube is sent; the server says which videos it accepts. */
export const isYoutubeLink = (link: string) => /^(https?:\/\/)?((www|m|music)\.)?(youtube\.com|youtu\.be)\/\S+$/i.test(link.trim());

/** The line under the name of a document. */
export function documentDetail(d: KnowledgeDocument): string {
  if (d.source_url && d.size === 0) return d.status === 'in_progress' ? 'YouTube · getting the captions' : 'YouTube';
  const size = `${d.source_url ? 'YouTube · ' : ''}${fileSize(d.size)}`;
  return d.status === 'completed' ? `${size} · ${d.chunks} chunk${d.chunks === 1 ? '' : 's'} · ${d.tokens.toLocaleString('en-US')} tokens` : size;
}

/** A video without captions: its text can only be pasted. */
export const canPasteInstead = (d: KnowledgeDocument) => d.status === 'failed' && d.error_code === 'transcript_unavailable';
