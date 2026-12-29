import React, { useCallback, useEffect, useState } from 'react';
import { AlertTriangle, ArrowLeft, BookOpen, ClipboardPaste, FileText, Loader2, Pencil, Plus, RefreshCw, Search, Trash2, Upload, Video } from 'lucide-react';
import { ApiError, apiService } from '../services/api';
import { ACCEPTED_FILES, ACCEPTED_LABEL, canPasteInstead, deleteWarning, documentDetail, isIndexing, isYoutubeLink, limitNotice, pageRanges, sortFiles } from '../services/knowledge';
import type { KnowledgeBase, KnowledgeDocument, KnowledgeMatch, KnowledgeStatus } from '../types';
import { useConfirm } from './ConfirmDialog';
import Modal from './Modal';
import StatusBadge from './StatusBadge';

const inputClass = 'w-full bg-[#212121] text-gray-200 border border-[#2d2d2d] rounded-md px-3 py-2 focus:ring-1 focus:ring-emerald-500 outline-none text-sm';
const smallButton = 'inline-flex items-center gap-1.5 rounded-md border border-[#2d2d2d] px-2.5 py-1.5 text-xs text-gray-300 hover:bg-[#2d2d2d] hover:text-white disabled:opacity-50';
const mainButton = 'inline-flex items-center gap-1.5 rounded-md bg-emerald-600 px-3 py-1.5 text-xs font-medium text-white hover:bg-emerald-500 disabled:opacity-50';

const messageOf = (err: unknown, fallback: string) => (err instanceof Error && err.message ? err.message : fallback);

interface FormProps {
  /** The base to edit; null to create one. */
  base: KnowledgeBase | null;
  status: KnowledgeStatus;
  onClose: () => void;
  onSaved: (base: KnowledgeBase) => void;
}

/** Create or edit a base. Errors stay here, with what was typed. */
const BaseForm: React.FC<FormProps> = ({ base, status, onClose, onSaved }) => {
  const [name, setName] = useState(base?.name ?? '');
  const [description, setDescription] = useState(base?.description ?? '');
  const [model, setModel] = useState(base?.embedding_model ?? status.default_embedding_model ?? '');
  const [error, setError] = useState<{ param: string | null; message: string } | null>(null);
  const [saving, setSaving] = useState(false);
  const suggested = status.embedding_models.find((m) => m.id === model);

  const save = async () => {
    setSaving(true);
    setError(null);
    try {
      onSaved(base
        ? await apiService.updateKnowledgeBase(base.id, { name, description })
        : await apiService.createKnowledgeBase({ name, description, ...(model.trim() ? { embedding_model: model.trim() } : {}) }));
    } catch (err) {
      setError({ param: err instanceof ApiError ? err.param : null, message: messageOf(err, 'Failed to save the base.') });
      setSaving(false);
    }
  };
  const errorOf = (param: string) => error?.param === param && <p role="alert" className="mt-1 text-xs text-red-400">{error.message}</p>;
  const known = ['name', 'description', 'embedding_model'];

  return (
    <Modal
      isOpen
      onClose={onClose}
      closeOnEsc={false}
      title={base ? 'Edit base' : 'New base'}
      footer={
        <div className="flex items-center justify-end gap-3">
          {error && !known.includes(error.param ?? '') && <p role="alert" className="flex-1 text-xs text-red-400">{error.message}</p>}
          <button onClick={onClose} className="px-3 py-1.5 text-sm text-gray-400 hover:text-white">Cancel</button>
          <button onClick={save} disabled={saving || !name.trim()} className={mainButton}>
            {saving && <Loader2 className="w-3.5 h-3.5 animate-spin" />}{base ? 'Save changes' : 'Create base'}
          </button>
        </div>
      }
    >
      <div className="space-y-4">
        <label className="block text-xs text-gray-400">
          Name
          <input autoFocus className={`${inputClass} mt-1`} maxLength={100} value={name} onChange={(e) => setName(e.target.value)} placeholder="Ex: Catalog" />
          {errorOf('name')}
        </label>
        <label className="block text-xs text-gray-400">
          Description
          <textarea className={`${inputClass} mt-1`} rows={3} maxLength={500} value={description} onChange={(e) => setDescription(e.target.value)}
                    placeholder="Ex: Prices, sizes and products of the store" />
          <span className="text-[11px] text-gray-500">The model reads the name and the description to know when to search.</span>
          {errorOf('description')}
        </label>
        <label className="block text-xs text-gray-400">
          Embedding model
          <input list="embedding-models" className={`${inputClass} mt-1 font-mono disabled:opacity-60`} disabled={base !== null} value={model}
                 onChange={(e) => setModel(e.target.value)} placeholder="provider:model" />
          <datalist id="embedding-models">
            {status.embedding_models.map((m) => <option key={m.id} value={m.id}>{m.note}</option>)}
          </datalist>
          {errorOf('embedding_model')}
          {!base && suggested && (
            <span className="block text-[11px] text-gray-400">{suggested.note}{suggested.price !== null && ` $${suggested.price} per 1M tokens.`}</span>
          )}
          <span className="block text-[11px] text-amber-300/80">
            {base ? 'The model of a base does not change: create another base to use a different one.' : 'It cannot be changed later.'}
          </span>
        </label>
      </div>
    </Modal>
  );
};

const PasteForm: React.FC<{ onClose: () => void; onSend: (name: string, text: string) => Promise<void> }> = ({ onClose, onSend }) => {
  const [name, setName] = useState('');
  const [text, setText] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [sending, setSending] = useState(false);
  const send = async () => {
    setSending(true);
    setError(null);
    try {
      await onSend(name, text);
    } catch (err) {
      setError(messageOf(err, 'Failed to add the text.'));
      setSending(false);
    }
  };
  return (
    <Modal isOpen onClose={onClose} closeOnEsc={!name && !text} title="Paste text" footer={
      <div className="flex items-center justify-end gap-3">
        {error && <p role="alert" className="flex-1 text-xs text-red-400">{error}</p>}
        <button onClick={onClose} className="px-3 py-1.5 text-sm text-gray-400 hover:text-white">Cancel</button>
        <button onClick={send} disabled={sending || !name.trim() || !text.trim()} className={mainButton}>Add text</button>
      </div>
    }>
      <div className="space-y-4">
        <label className="block text-xs text-gray-400">
          Name
          <input autoFocus className={`${inputClass} mt-1`} maxLength={255} value={name} onChange={(e) => setName(e.target.value)} placeholder="Ex: Opening hours" />
        </label>
        <label className="block text-xs text-gray-400">
          Text
          <textarea className={`${inputClass} mt-1`} rows={12} value={text} onChange={(e) => setText(e.target.value)} />
        </label>
      </div>
    </Modal>
  );
};

/** The captions of a video. The server refuses what is not one video. */
const VideoForm: React.FC<{ onClose: () => void; onSend: (url: string, language: string) => Promise<void> }> = ({ onClose, onSend }) => {
  const [url, setUrl] = useState('');
  const [language, setLanguage] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [sending, setSending] = useState(false);
  const send = async (e: React.FormEvent) => {
    e.preventDefault();
    if (sending || !isYoutubeLink(url)) return;
    setSending(true);
    setError(null);
    try {
      await onSend(url.trim(), language.trim());
    } catch (err) {
      setError(messageOf(err, 'Failed to add the video.'));
      setSending(false);
    }
  };
  return (
    <Modal isOpen onClose={onClose} closeOnEsc={!url && !language} title="Add YouTube video" footer={
      <div className="flex items-center justify-end gap-3">
        {error && <p role="alert" className="flex-1 text-xs text-red-400">{error}</p>}
        <button onClick={onClose} className="px-3 py-1.5 text-sm text-gray-400 hover:text-white">Cancel</button>
        <button type="submit" form="youtube-video" disabled={sending || !isYoutubeLink(url)} className={mainButton}>
          {sending && <Loader2 className="w-3.5 h-3.5 animate-spin" />}Add video
        </button>
      </div>
    }>
      <form id="youtube-video" onSubmit={send} className="space-y-4">
        <label className="block text-xs text-gray-400">
          Link of the video
          <input autoFocus className={`${inputClass} mt-1`} value={url} onChange={(e) => setUrl(e.target.value)} placeholder="https://www.youtube.com/watch?v=..." />
          <span className="text-[11px] text-gray-500">One video at a time, and only videos with captions, written or automatic.</span>
        </label>
        <label className="block text-xs text-gray-400">
          Language (optional)
          <input className={`${inputClass} mt-1`} maxLength={20} value={language} onChange={(e) => setLanguage(e.target.value)} placeholder="Ex: en or pt-BR" />
          <span className="text-[11px] text-gray-500">Empty, or when the video does not have it: the language spoken in the video. Nothing is translated.</span>
        </label>
        <p className="text-[11px] text-amber-300/80">
          Apify gets the captions and charges your account for each video, usually less than US$ 0.01. Use your own videos, or those you are allowed to use.
        </p>
      </form>
    </Modal>
  );
};

/** Asks the base as the model does, without a conversation. */
const TestSearch: React.FC<{ baseId: string }> = ({ baseId }) => {
  const [query, setQuery] = useState('');
  const [matches, setMatches] = useState<KnowledgeMatch[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [searching, setSearching] = useState(false);
  const search = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!query.trim()) return;
    setSearching(true);
    setError(null);
    try {
      setMatches(await apiService.searchKnowledge(baseId, query));
    } catch (err) {
      setMatches(null);
      setError(messageOf(err, 'The search failed.'));
    } finally {
      setSearching(false);
    }
  };
  return (
    <section aria-label="Test search" className="rounded-lg border border-[#2d2d2d] bg-[#171717] p-4">
      <h3 className="text-sm font-semibold text-white">Test search</h3>
      <p className="mt-0.5 text-xs text-gray-500">See what the model would find, without a conversation.</p>
      <form onSubmit={search} className="mt-3 flex gap-2">
        <input aria-label="Question" className={inputClass} value={query} onChange={(e) => setQuery(e.target.value)} placeholder="Ex: How long do I have to exchange a product?" />
        <button type="submit" disabled={searching || !query.trim()} className={mainButton}>
          {searching ? <Loader2 className="w-3.5 h-3.5 animate-spin" /> : <Search className="w-3.5 h-3.5" />}Search
        </button>
      </form>
      {error && <p role="alert" className="mt-3 text-xs text-red-400">{error}</p>}
      {matches && matches.length === 0 && <p className="mt-3 text-xs text-gray-500">Nothing was found: the base has no indexed documents.</p>}
      {matches && matches.length > 0 && (
        <ol className="mt-3 space-y-2">
          {matches.map((m, i) => (
            <li key={i} className="rounded-md border border-[#2d2d2d] bg-[#111] p-3">
              <p className="flex items-center gap-2 text-xs text-gray-400">
                <span className="min-w-0 truncate text-gray-200">{m.filename}</span>
                {m.attributes.page !== undefined && <span className="shrink-0">page {m.attributes.page}</span>}
                <span className="ml-auto shrink-0 font-mono text-emerald-300" title="From 0 to 1: how close the passage is to the question">{m.score.toFixed(2)}</span>
              </p>
              <p className="mt-1.5 max-h-40 overflow-y-auto whitespace-pre-wrap break-words text-xs text-gray-300">{m.content.map((c) => c.text).join('\n')}</p>
            </li>
          ))}
        </ol>
      )}
    </section>
  );
};

interface DetailProps {
  base: KnowledgeBase;
  status: KnowledgeStatus;
  onEdit: () => void;
  onDelete: () => void;
  /** The counts of the base may have changed. */
  onChanged: () => void;
}

const BaseDetail: React.FC<DetailProps> = ({ base, status, onEdit, onDelete, onChanged }) => {
  const confirm = useConfirm();
  const [documents, setDocuments] = useState<KnowledgeDocument[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [refused, setRefused] = useState<{ name: string; reason: string }[]>([]);
  const [sending, setSending] = useState<string | null>(null);
  const [dragging, setDragging] = useState(false);
  const [pasting, setPasting] = useState(false);
  const [addingVideo, setAddingVideo] = useState(false);

  const load = useCallback(async () => {
    try {
      setDocuments(await apiService.listDocuments(base.id));
      setError(null);
    } catch (err) {
      setError(messageOf(err, 'Failed to load the documents.'));
    }
  }, [base.id]);
  const refresh = useCallback(() => {
    load();
    onChanged();
  }, [load, onChanged]);

  useEffect(() => {
    load();
  }, [load]);

  const indexing = documents !== null && isIndexing(documents);
  useEffect(() => {
    if (!indexing) return;
    const tick = () => {
      if (document.visibilityState === 'visible') refresh();
    };
    const timer = window.setInterval(tick, 2000);
    document.addEventListener('visibilitychange', tick);
    return () => {
      window.clearInterval(timer);
      document.removeEventListener('visibilitychange', tick);
    };
  }, [indexing, refresh]);

  const sendFiles = async (files: File[]) => {
    const sorted = sortFiles(files);
    const failed = [...sorted.refused];
    setRefused(failed);
    for (const [i, file] of sorted.accepted.entries()) {
      setSending(`Sending ${file.name} (${i + 1} of ${sorted.accepted.length})`);
      try {
        await apiService.uploadDocument(base.id, file);
      } catch (err) {
        failed.push({ name: file.name, reason: messageOf(err, 'not sent.') });
        setRefused([...failed]);
      }
      refresh();
    }
    setSending(null);
  };

  const act = async (action: () => Promise<unknown>, fallback: string) => {
    try {
      await action();
      refresh();
    } catch (err) {
      setError(messageOf(err, fallback));
    }
  };

  const remove = async (d: KnowledgeDocument) => {
    if (await confirm.ask({ title: 'Remove document', message: `${d.name} will be removed from ${base.name}, and no longer found.`, confirmLabel: 'Remove' })) {
      await act(() => apiService.deleteDocument(base.id, d.id), 'Failed to remove the document.');
    }
  };

  return (
    <div className="space-y-4">
      {confirm.dialog}
      <section className="rounded-lg border border-[#2d2d2d] bg-[#171717] p-4">
        <div className="flex items-start gap-3">
          <div className="min-w-0 flex-1">
            <h2 className="break-words text-base font-semibold text-white">{base.name}</h2>
            {base.description && <p className="mt-1 break-words text-sm text-gray-400">{base.description}</p>}
            <p className="mt-2 break-all text-xs text-gray-500">
              <span className="font-mono">{base.embedding_model}</span> · {base.chunks.toLocaleString('en-US')} chunks · <span className="font-mono">{base.id}</span>
            </p>
          </div>
          <button onClick={onEdit} className={smallButton}><Pencil className="w-3.5 h-3.5" />Edit</button>
          <button onClick={onDelete} className={`${smallButton} hover:text-red-300`}><Trash2 className="w-3.5 h-3.5" />Delete</button>
        </div>
        <p className="mt-3 text-xs text-gray-400">
          {base.assistants.length
            ? <>Used by {base.assistants.map((a) => a.name || a.id).join(', ')}.</>
            : 'No assistant uses it yet: link it in the Knowledge section of the assistant editor.'}
        </p>
        {base.assistants.filter((a) => a.over_limit).map((a) => (
          <p key={a.id} role="note" className="mt-2 flex items-start gap-2 rounded-md border border-amber-500/40 bg-amber-500/10 px-3 py-2 text-xs text-amber-300">
            <AlertTriangle className="mt-0.5 w-3.5 h-3.5 shrink-0" />
            <span>{a.name || a.id}: {limitNotice(a.chunks, status)}</span>
          </p>
        ))}
        <p className="mt-2 text-xs text-gray-500">
          Whoever talks to an assistant can get what is in its bases: do not link internal documents to a public channel.
        </p>
      </section>

      <section
        aria-label="Documents"
        onDragOver={(e) => { e.preventDefault(); setDragging(true); }}
        onDragLeave={(e) => { if (!e.currentTarget.contains(e.relatedTarget as Node | null)) setDragging(false); }}
        onDrop={(e) => { e.preventDefault(); setDragging(false); if (sending === null) sendFiles([...e.dataTransfer.files]); }}
        className={`rounded-lg border bg-[#171717] ${dragging ? 'border-emerald-500 border-dashed' : 'border-[#2d2d2d]'}`}
      >
        <header className="flex flex-wrap items-center gap-2 border-b border-[#2d2d2d] px-4 py-3">
          <h3 className="mr-auto text-sm font-semibold text-white">Documents</h3>
          <button onClick={() => setPasting(true)} className={smallButton}><ClipboardPaste className="w-3.5 h-3.5" />Paste text</button>
          <button onClick={() => setAddingVideo(true)} disabled={!status.youtube_available} className={smallButton}
                  title={status.youtube_available ? undefined : 'Set APIFY_TOKEN on the server and restart it to add videos.'}>
            <Video className="w-3.5 h-3.5" />Add YouTube video
          </button>
          <label className={`${mainButton} ${sending !== null ? 'pointer-events-none opacity-50' : 'cursor-pointer'} focus-within:ring-1 focus-within:ring-white`}>
            <Upload className="w-3.5 h-3.5" />Send files
            <input type="file" multiple accept={ACCEPTED_FILES} className="sr-only" disabled={sending !== null}
                   onChange={(e) => { sendFiles([...(e.target.files ?? [])]); e.target.value = ''; }} />
          </label>
        </header>
        {!status.youtube_available && <p className="px-4 pt-3 text-xs text-gray-500">YouTube videos need <span className="font-mono">APIFY_TOKEN</span>, the token of an Apify account, on the server.</p>}
        {sending && <p role="status" className="flex items-center gap-2 px-4 pt-3 text-xs text-sky-300"><Loader2 className="w-3.5 h-3.5 animate-spin" />{sending}</p>}
        {error && <p role="alert" className="px-4 pt-3 text-xs text-red-400">{error}</p>}
        {refused.length > 0 && (
          <ul role="alert" className="space-y-1 px-4 pt-3 text-xs text-red-300">
            {refused.map((r, i) => <li key={i} className="break-words"><span className="font-medium">{r.name}</span>: {r.reason}</li>)}
          </ul>
        )}
        {documents === null ? (
          !error && <p className="px-4 py-6 text-center text-xs text-gray-500">Loading...</p>
        ) : documents.length === 0 ? (
          <p className="px-4 py-10 text-center text-xs text-gray-500">Drop files here, or use Send files. {ACCEPTED_LABEL}.</p>
        ) : (
          <ul>
            {documents.map((d) => (
              <li key={d.id} className="flex items-start gap-3 border-t border-[#2d2d2d] px-4 py-2.5 first:border-t-0">
                {d.source_url ? <Video className="mt-0.5 w-4 h-4 shrink-0 text-gray-500" /> : <FileText className="mt-0.5 w-4 h-4 shrink-0 text-gray-500" />}
                <div className="min-w-0 flex-1">
                  <p className="truncate text-sm text-gray-200" title={d.name}>
                    {d.source_url
                      ? <a href={d.source_url} target="_blank" rel="noopener noreferrer" className="hover:underline">{d.name}</a>
                      : d.name}
                  </p>
                  <p className="text-xs text-gray-500">{documentDetail(d)}</p>
                  {d.skipped_pages > 0 && (
                    <p className="mt-0.5 break-words text-xs text-amber-300/90">
                      {d.skipped_pages} page{d.skipped_pages === 1 ? '' : 's'} left out, only images with no text to read
                      {d.skipped_page_numbers?.length ? `: page${d.skipped_pages === 1 ? '' : 's'} ${pageRanges(d.skipped_page_numbers)} of the PDF` : ''}.
                      {' '}Text inside the figures of the other pages is not read either.
                    </p>
                  )}
                  {d.error && <p className="mt-0.5 break-words text-xs text-red-300">{d.error}</p>}
                </div>
                <StatusBadge status={d.status} />
                {canPasteInstead(d) && (
                  <button onClick={() => setPasting(true)} className={smallButton}><ClipboardPaste className="w-3.5 h-3.5" />Paste text</button>
                )}
                {d.status === 'failed' && (
                  <button onClick={() => act(() => apiService.retryDocument(base.id, d.id), 'Failed to try again.')} className={smallButton}>
                    <RefreshCw className="w-3.5 h-3.5" />Retry
                  </button>
                )}
                <button onClick={() => remove(d)} title={`Remove ${d.name}`} aria-label={`Remove ${d.name}`} className="p-1.5 text-gray-500 hover:text-red-300">
                  <Trash2 className="w-3.5 h-3.5" />
                </button>
              </li>
            ))}
          </ul>
        )}
      </section>

      <TestSearch baseId={base.id} />
      {addingVideo && (
        <VideoForm onClose={() => setAddingVideo(false)} onSend={async (url, language) => {
          await apiService.addYoutubeVideo(base.id, url, language);
          setAddingVideo(false);
          refresh();
        }} />
      )}
      {pasting && (
        <PasteForm onClose={() => setPasting(false)} onSend={async (name, text) => {
          await apiService.pasteDocument(base.id, name, text);
          setPasting(false);
          refresh();
        }} />
      )}
    </div>
  );
};

/** The knowledge bases: documents that the assistants search before answering. */
const KnowledgeView: React.FC<{ onBack: () => void; onError: (message: string) => void }> = ({ onBack, onError }) => {
  const confirm = useConfirm();
  const [status, setStatus] = useState<KnowledgeStatus | null>(null);
  const [bases, setBases] = useState<KnowledgeBase[] | null>(null);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [form, setForm] = useState<{ base: KnowledgeBase | null } | null>(null);
  const [failed, setFailed] = useState<string | null>(null);

  const reload = useCallback(async () => {
    try {
      setBases(await apiService.listKnowledgeBases());
    } catch (err) {
      onError(messageOf(err, 'Failed to load the knowledge bases.'));
    }
  }, [onError]);

  useEffect(() => {
    apiService.getKnowledgeStatus()
      .then((s) => {
        setStatus(s);
        if (s.available) reload();
      })
      .catch((err) => setFailed(messageOf(err, 'Failed to load the knowledge bases.')));
  }, [reload]);

  const selected = bases?.find((b) => b.id === selectedId) ?? bases?.[0] ?? null;

  const remove = async (base: KnowledgeBase) => {
    if (!(await confirm.ask({ title: `Delete ${base.name}`, message: deleteWarning(base), confirmLabel: 'Delete' }))) return;
    try {
      await apiService.deleteKnowledgeBase(base.id);
    } catch (err) {
      onError(messageOf(err, 'Failed to delete the base.'));
    }
    reload();
  };

  return (
    <div className="flex min-h-0 min-w-0 flex-1 flex-col text-gray-200">
      {confirm.dialog}
      <header className="flex h-14 shrink-0 items-center justify-between border-b border-[#2d2d2d] bg-[#111] px-6">
        <button onClick={onBack} className="inline-flex items-center gap-2 text-sm text-gray-400 hover:text-white">
          <ArrowLeft className="w-4 h-4" />Chat
        </button>
        <h1 className="flex items-center gap-2 text-sm font-semibold text-white"><BookOpen className="w-4 h-4 text-emerald-300" />Knowledge</h1>
        {status?.available
          ? <button onClick={() => setForm({ base: null })} className={mainButton}><Plus className="w-3.5 h-3.5" />New base</button>
          : <span className="w-16" />}
      </header>

      {failed ? (
        <p role="alert" className="m-auto text-sm text-red-400">{failed}</p>
      ) : !status || (status.available && !bases) ? (
        <p className="m-auto text-sm text-gray-500">Loading...</p>
      ) : !status.available ? (
        <div className="m-auto max-w-lg px-6 text-center">
          <AlertTriangle className="mx-auto w-8 h-8 text-amber-300" />
          <h2 className="mt-3 text-base font-semibold text-white">Knowledge bases are not available</h2>
          <p className="mt-2 text-sm text-gray-400">{status.reason}</p>
          <p className="mt-2 text-sm text-gray-500">Restart the server after changing it. The rest of the panel works without it.</p>
        </div>
      ) : bases!.length === 0 ? (
        <div className="m-auto max-w-lg px-6 text-center">
          <BookOpen className="mx-auto w-8 h-8 text-emerald-300" />
          <h2 className="mt-3 text-base font-semibold text-white">No bases yet</h2>
          <p className="mt-2 text-sm text-gray-400">
            A base holds documents, such as a catalog or a policy. Link it to an assistant, and the model searches it before answering, in the chat, in the API and in the channels.
          </p>
          <button onClick={() => setForm({ base: null })} className={`${mainButton} mt-4`}><Plus className="w-3.5 h-3.5" />New base</button>
        </div>
      ) : (
        <div className="flex min-h-0 flex-1">
          <nav aria-label="Bases" className="w-72 shrink-0 overflow-y-auto border-r border-[#2d2d2d] bg-[#111] p-2">
            {bases!.map((b) => (
              <button key={b.id} onClick={() => setSelectedId(b.id)} aria-current={b.id === selected?.id}
                      className={`w-full rounded-md px-3 py-2 text-left ${b.id === selected?.id ? 'bg-[#2d2d2d]' : 'hover:bg-[#1e1e1e]'}`}>
                <span className="flex items-center gap-1.5 text-sm text-gray-100">
                  <span className="truncate">{b.name}</span>
                  {b.assistants.some((a) => a.over_limit) && <AlertTriangle className="w-3.5 h-3.5 shrink-0 text-amber-300" aria-label="Over the limit of chunks" />}
                </span>
                <span className="block truncate text-xs text-gray-500">
                  {b.documents.total} document{b.documents.total === 1 ? '' : 's'}
                  {b.documents.in_progress > 0 && ` · ${b.documents.in_progress} indexing`}
                  {b.documents.failed > 0 && <span className="text-red-300"> · {b.documents.failed} failed</span>}
                </span>
                <span className="block truncate text-xs text-gray-500">
                  {b.assistants.length ? b.assistants.map((a) => a.name || a.id).join(', ') : 'No assistant'}
                </span>
              </button>
            ))}
          </nav>
          <main className="min-w-0 flex-1 overflow-y-auto p-6">
            <div className="mx-auto max-w-4xl">
              {selected && (
                <BaseDetail key={selected.id} base={selected} status={status} onChanged={reload}
                            onEdit={() => setForm({ base: selected })} onDelete={() => remove(selected)} />
              )}
            </div>
          </main>
        </div>
      )}

      {form && status && (
        <BaseForm base={form.base} status={status} onClose={() => setForm(null)} onSaved={(b) => {
          setForm(null);
          setSelectedId(b.id);
          reload();
        }} />
      )}
    </div>
  );
};

export default KnowledgeView;
