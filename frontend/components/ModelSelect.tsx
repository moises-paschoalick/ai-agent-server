import React, { useEffect, useMemo, useRef, useState } from 'react';
import { Check, ChevronDown, ExternalLink, Search, Star, X } from 'lucide-react';
import { ModelInfo } from '../types';
import {
  IMAGE_OUTPUT_NOTICE,
  MODEL_SORTS,
  ModelCategory,
  ModelSort,
  isFree,
  sortModels,
  drawsImages,
  filterModels,
  noToolsNotice,
  takesNoTools,
  formatContext,
  formatPrice,
  inCategory,
  modelCategories,
  modelFromId,
  modelOptions,
  modelPage,
  modelSections,
  providerLabel,
  providerSite,
} from '../services/mappers';

/** The chosen "Sort by", remembered in this browser. */
const SORT_KEY = 'model_sort';

function savedSort(): ModelSort {
  const saved = localStorage.getItem(SORT_KEY);
  return MODEL_SORTS.some((s) => s.id === saved) ? (saved as ModelSort) : 'value';
}

/** Models shown per provider before "Show all": favorites first, then the newest. */
const MAIN_COUNT = 6;
/** Per provider while searching, before "Show all". */
const SEARCH_COUNT = 30;

const CATEGORIES: { id: ModelCategory; label: string; hint: string }[] = [
  { id: 'text', label: 'Text', hint: 'Replies in text only: the best fit for chat bots and tools (recommended)' },
  { id: 'image', label: 'Image', hint: 'Also reads images' },
  { id: 'ocr', label: 'OCR', hint: 'Reads documents and text in images' },
  { id: 'all', label: 'All', hint: 'Every chat model, including those that also generate images' },
];

const BADGE: Record<Exclude<ModelCategory, 'all'>, string> = {
  text: 'bg-[#2d2d2d] text-gray-300',
  image: 'bg-sky-500/15 text-sky-300',
  ocr: 'bg-amber-500/15 text-amber-300',
};

interface ModelSelectProps {
  models: ModelInfo[];
  value: string;
  onChange: (model: string) => void;
  className?: string;
  /** The assistant (or the global settings) declares tools of its own. */
  hasTools?: boolean;
}

/**
 * Model selector (GET /v1/models): a field showing the current model that opens a picker with
 * search, category filters (text, image, OCR), the main models of each provider in a 3-column grid
 * with "Show all", and links to each model's page on the provider's site. Models that also return
 * images carry an "image output" tag, and choosing one shows that only the text reply is used; models
 * that take no tools carry a "no tools" tag, with a warning that asks to remove the tools when
 * {@code hasTools}.
 */
const ModelSelect: React.FC<ModelSelectProps> = ({ models, value, onChange, className = '', hasTools = false }) => {
  const [open, setOpen] = useState(false);
  const current = models.find((m) => m.id === value) ?? (value ? modelFromId(value) : null);

  return (
    <>
      <button
        type="button"
        onClick={() => setOpen(true)}
        className={`${className} flex items-center gap-2 text-left`}
        aria-haspopup="dialog"
        title={value || undefined}
      >
        <span className="min-w-0 flex-1">
          {current ? (
            <>
              <span className="block truncate text-gray-200">{current.display_name ?? current.id}</span>
              {current.display_name && <span className="block truncate font-mono text-[11px] text-gray-500">{current.id}</span>}
            </>
          ) : (
            <span className="text-gray-500">Select a model</span>
          )}
        </span>
        {current && (
          <span className="shrink-0 rounded bg-[#2d2d2d] px-1.5 py-0.5 text-[10px] font-medium text-gray-300">
            {current.owned_by === 'alias' ? 'Alias' : providerLabel(current.owned_by)}
          </span>
        )}
        <ChevronDown className="w-4 h-4 shrink-0 text-gray-500" />
      </button>
      {drawsImages(current) && <p className="mt-1 text-xs text-amber-300/80">{IMAGE_OUTPUT_NOTICE}</p>}
      {noToolsNotice(current, hasTools) && (
        <p className={`mt-1 text-xs ${hasTools ? 'text-red-400' : 'text-amber-300/80'}`}>{noToolsNotice(current, hasTools)}</p>
      )}
      {open && (
        <ModelPicker
          models={models}
          value={value}
          onClose={() => setOpen(false)}
          onPick={(id) => {
            setOpen(false);
            if (id && id !== value) onChange(id);
          }}
        />
      )}
    </>
  );
};

interface ModelPickerProps {
  models: ModelInfo[];
  value: string;
  onPick: (id: string) => void;
  onClose: () => void;
}

const ModelPicker: React.FC<ModelPickerProps> = ({ models, value, onPick, onClose }) => {
  const [query, setQuery] = useState('');
  const [category, setCategory] = useState<ModelCategory>('text');
  const [provider, setProvider] = useState<string | null>(null);
  const [expanded, setExpanded] = useState<Set<string>>(new Set());
  const [sort, setSort] = useState<ModelSort>(savedSort);
  const [freeOpen, setFreeOpen] = useState(false);
  const changeSort = (next: ModelSort) => {
    setSort(next);
    localStorage.setItem(SORT_KEY, next);
  };
  const searchRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    searchRef.current?.focus();
    // Capture phase on window, so an enclosing Modal (bubble phase) does not close too
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        e.stopPropagation();
        onClose();
      }
    };
    window.addEventListener('keydown', onKey, true);
    return () => window.removeEventListener('keydown', onKey, true);
  }, [onClose]);

  const all = useMemo(() => modelOptions(models, value), [models, value]);
  const searched = useMemo(() => filterModels(all, query), [all, query]);
  const counts = useMemo(
    () => Object.fromEntries(CATEGORIES.map((c) => [c.id, searched.filter((m) => inCategory(m, c.id)).length])),
    [searched],
  );
  const sections = useMemo(
    () => modelSections(searched.filter((m) => !isFree(m) && inCategory(m, category)), sort),
    [searched, category, sort],
  );
  const free = useMemo(
    () => sortModels(searched.filter((m) => isFree(m) && inCategory(m, category) && (!provider || m.owned_by === provider)), sort),
    [searched, category, provider, sort],
  );
  const scored = useMemo(() => all.some((m) => m.scores), [all]);
  const providers = useMemo(() => modelSections(all).map((s) => s.provider), [all]);
  const visible = provider ? sections.filter((s) => s.provider === provider) : sections;

  const typed = query.trim();
  const custom = typed && !all.some((m) => m.id === typed) ? typed : null;
  const limit = typed ? SEARCH_COUNT : MAIN_COUNT;

  const toggle = (p: string) =>
    setExpanded((prev) => {
      const next = new Set(prev);
      if (next.has(p)) next.delete(p);
      else next.add(p);
      return next;
    });

  const onSearchKey = (e: React.KeyboardEvent<HTMLInputElement>) => {
    if (e.key !== 'Enter') return;
    e.preventDefault();
    const first = visible[0]?.models[0];
    if (first) onPick(first.id);
    else if (custom) onPick(custom);
  };

  return (
    <div
      className="fixed inset-0 z-[70] flex items-center justify-center bg-black/60 backdrop-blur-sm p-2 sm:p-4"
      onMouseDown={(e) => e.target === e.currentTarget && onClose()}
    >
      <div
        role="dialog"
        aria-modal="true"
        aria-label="Choose a model"
        className="flex h-[88vh] w-full max-w-5xl flex-col overflow-hidden rounded-lg border border-[#2d2d2d] bg-[#1a1a1a] shadow-2xl"
      >
        <div className="space-y-3 border-b border-[#2d2d2d] p-4">
          <div className="flex items-center justify-between gap-3">
            <h2 className="text-lg font-bold text-white">Choose a model</h2>
            <button type="button" onClick={onClose} className="rounded p-1 text-gray-400 hover:bg-[#2d2d2d] hover:text-white" aria-label="Close">
              <X className="h-5 w-5" />
            </button>
          </div>
          <div className="relative">
            <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-gray-500" />
            <input
              ref={searchRef}
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              onKeyDown={onSearchKey}
              placeholder="Search by name or id, or type any provider:model"
              spellCheck={false}
              className="w-full rounded-md border border-[#2d2d2d] bg-[#212121] py-2 pl-9 pr-3 text-sm text-gray-200 outline-none focus:ring-1 focus:ring-emerald-500"
            />
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <div role="tablist" className="flex rounded-md border border-[#2d2d2d] bg-[#212121] p-0.5">
              {CATEGORIES.map((c) => (
                <button
                  key={c.id}
                  type="button"
                  role="tab"
                  aria-selected={category === c.id}
                  title={c.hint}
                  onClick={() => setCategory(c.id)}
                  className={`rounded px-3 py-1 text-xs font-medium transition ${
                    category === c.id ? 'bg-emerald-600 text-white' : 'text-gray-400 hover:text-gray-200'
                  }`}
                >
                  {c.label} <span className="opacity-60">{counts[c.id]}</span>
                </button>
              ))}
            </div>
            <label className="flex items-center gap-1.5 text-xs text-gray-400">
              Sort by
              <select
                value={sort}
                onChange={(e) => changeSort(e.target.value as ModelSort)}
                title={MODEL_SORTS.find((s) => s.id === sort)?.hint}
                className="rounded-md border border-[#2d2d2d] bg-[#212121] px-2 py-1 text-xs text-gray-200 outline-none focus:ring-1 focus:ring-emerald-500"
              >
                {MODEL_SORTS.map((s) => (
                  <option key={s.id} value={s.id}>
                    {s.label}
                  </option>
                ))}
              </select>
            </label>
            <div className="flex flex-wrap gap-1">
              {[null, ...providers].map((p) => (
                <button
                  key={p ?? 'all'}
                  type="button"
                  onClick={() => setProvider(p)}
                  className={`rounded-full border px-2.5 py-0.5 text-xs transition ${
                    provider === p
                      ? 'border-emerald-500 text-emerald-300'
                      : 'border-[#2d2d2d] text-gray-400 hover:text-gray-200'
                  }`}
                >
                  {p ? providerLabel(p) : 'All providers'}
                </button>
              ))}
            </div>
          </div>
        </div>

        <div className="flex-1 space-y-6 overflow-y-auto p-4">
          {custom && (
            <button
              type="button"
              onClick={() => onPick(custom)}
              className="w-full rounded-md border border-dashed border-[#3a3a3a] px-3 py-2 text-left text-sm hover:border-emerald-500"
            >
              <span className="text-gray-400">Use </span>
              <span className="break-all font-mono text-emerald-400">{custom}</span>
              <span className="text-gray-500"> as the model id</span>
            </button>
          )}

          {visible.map((section) => {
            const isOpen = expanded.has(section.provider);
            const shown = isOpen ? section.models : section.models.slice(0, limit);
            const rest = section.models.length - shown.length;
            const site = providerSite(section.provider);
            return (
              <section key={section.provider}>
                <div className="mb-2 flex items-baseline justify-between gap-2">
                  <h3 className="text-xs font-semibold uppercase tracking-wider text-gray-400">
                    {providerLabel(section.provider)} <span className="font-normal text-gray-600">{section.models.length}</span>
                  </h3>
                  {site && (
                    <a
                      href={site}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="inline-flex items-center gap-1 text-xs text-gray-500 hover:text-emerald-400"
                    >
                      All {providerLabel(section.provider)} models <ExternalLink className="h-3 w-3" />
                    </a>
                  )}
                </div>
                <div className="grid grid-cols-1 gap-2 sm:grid-cols-2 lg:grid-cols-3">
                  {shown.map((m) => (
                    <ModelCard key={m.id} model={m} selected={m.id === value} onPick={() => onPick(m.id)} />
                  ))}
                </div>
                {(rest > 0 || isOpen) && section.models.length > limit && (
                  <button
                    type="button"
                    onClick={() => toggle(section.provider)}
                    className="mt-2 inline-flex items-center gap-1 rounded px-2 py-1 text-xs text-emerald-400 hover:bg-[#232323]"
                  >
                    <ChevronDown className={`h-3.5 w-3.5 transition ${isOpen ? 'rotate-180' : ''}`} />
                    {isOpen ? 'Show fewer' : `Show all ${section.models.length} ${providerLabel(section.provider)} models`}
                  </button>
                )}
              </section>
            );
          })}

          {free.length > 0 && (
            <section>
              <button
                type="button"
                onClick={() => setFreeOpen((open) => !open)}
                aria-expanded={freeOpen}
                className="mb-2 inline-flex items-center gap-1 text-xs font-semibold uppercase tracking-wider text-gray-400 hover:text-gray-200"
              >
                <ChevronDown className={`h-3.5 w-3.5 transition ${freeOpen ? '' : '-rotate-90'}`} />
                Free (for testing) <span className="font-normal text-gray-600">{free.length}</span>
              </button>
              {freeOpen && (
                <>
                  <p className="mb-2 text-xs text-amber-300/80">
                    Free models usually have low usage limits and lower quality, and some providers may use the conversations.
                  </p>
                  <div className="grid grid-cols-1 gap-2 sm:grid-cols-2 lg:grid-cols-3">
                    {free.map((m) => (
                      <ModelCard key={m.id} model={m} selected={m.id === value} onPick={() => onPick(m.id)} />
                    ))}
                  </div>
                </>
              )}
            </section>
          )}

          {visible.length === 0 && free.length === 0 && !custom && (
            <p className="py-10 text-center text-sm text-gray-500">No models match.</p>
          )}
        </div>
        {scored && (
          <div className="space-y-0.5 border-t border-[#2d2d2d] px-4 py-2 text-[11px] text-gray-500">
            <p>
              <span className="font-medium text-gray-400">IQ</span> = Artificial Analysis Intelligence Index (0-100): the
              model's average over reasoning, knowledge, math and coding benchmarks. Higher is better.
            </p>
            <p>
              Scores:{' '}
              <a href="https://artificialanalysis.ai/" target="_blank" rel="noopener noreferrer" className="underline hover:text-emerald-400">
                Artificial Analysis
              </a>
              , via{' '}
              <a href="https://openrouter.ai/models" target="_blank" rel="noopener noreferrer" className="underline hover:text-emerald-400">
                OpenRouter
              </a>
              . Full rankings:{' '}
              <a
                href="https://artificialanalysis.ai/leaderboards/models"
                target="_blank"
                rel="noopener noreferrer"
                className="underline hover:text-emerald-400"
              >
                Artificial Analysis leaderboard
              </a>{' '}
              ·{' '}
              <a href="https://openrouter.ai/rankings" target="_blank" rel="noopener noreferrer" className="underline hover:text-emerald-400">
                OpenRouter rankings
              </a>
            </p>
          </div>
        )}
      </div>
    </div>
  );
};

const ModelCard: React.FC<{ model: ModelInfo; selected: boolean; onPick: () => void }> = ({ model: m, selected, onPick }) => {
  const page = modelPage(m);
  const context = formatContext(m.context_window);
  const price = formatPrice(m.pricing);
  return (
    <div
      role="button"
      tabIndex={0}
      aria-pressed={selected}
      onClick={onPick}
      onKeyDown={(e) => {
        if (e.key === 'Enter' || e.key === ' ') {
          e.preventDefault();
          onPick();
        }
      }}
      className={`group flex cursor-pointer flex-col gap-1.5 rounded-md border p-3 outline-none transition focus-visible:ring-1 focus-visible:ring-emerald-500 ${
        selected ? 'border-emerald-500 bg-emerald-500/5' : 'border-[#2d2d2d] bg-[#212121] hover:border-[#444]'
      }`}
    >
      <div className="flex items-start gap-2">
        <span className="min-w-0 flex-1">
          <span className="block truncate text-sm text-gray-100" title={m.display_name ?? m.id}>
            {m.display_name ?? m.id.slice(m.id.indexOf(':') + 1)}
          </span>
          <span className="block truncate font-mono text-[11px] text-gray-500" title={m.id}>
            {m.id}
          </span>
        </span>
        {m.favorite && <Star className="mt-0.5 h-3.5 w-3.5 shrink-0 fill-amber-400 text-amber-400" aria-label="Favorite" />}
        {selected && <Check className="mt-0.5 h-4 w-4 shrink-0 text-emerald-400" aria-label="Selected" />}
      </div>
      <div className="flex items-center gap-1.5">
        {modelCategories(m).map((c) => (
          <span key={c} className={`rounded px-1.5 py-0.5 text-[10px] font-medium uppercase ${BADGE[c]}`}>
            {c === 'ocr' ? 'OCR' : c}
          </span>
        ))}
        {drawsImages(m) && (
          <span className="rounded bg-fuchsia-500/15 px-1.5 py-0.5 text-[10px] font-medium uppercase text-fuchsia-300" title={IMAGE_OUTPUT_NOTICE}>
            image output
          </span>
        )}
        {m.scores?.intelligence != null && (
          <span
            className="rounded bg-emerald-500/15 px-1.5 py-0.5 text-[10px] font-medium text-emerald-300"
            title="Artificial Analysis Intelligence Index (0-100)"
          >
            IQ {m.scores.intelligence}
          </span>
        )}
        {takesNoTools(m) && (
          <span className="rounded bg-red-500/15 px-1.5 py-0.5 text-[10px] font-medium uppercase text-red-300" title="This model does not support tools.">
            no tools
          </span>
        )}
        {context && <span className="text-[11px] text-gray-500">{context} ctx</span>}
        {price && (
          <span className="text-[11px] text-gray-500" title="US$ per 1M tokens: input / output">
            {price}
          </span>
        )}
        {page && (
          <a
            href={page}
            target="_blank"
            rel="noopener noreferrer"
            onClick={(e) => e.stopPropagation()}
            onKeyDown={(e) => e.stopPropagation()}
            className="ml-auto rounded p-0.5 text-gray-500 hover:text-emerald-400"
            title="Open on the provider's site"
            aria-label={`Open ${m.id} on the provider's site`}
          >
            <ExternalLink className="h-3.5 w-3.5" />
          </a>
        )}
      </div>
    </div>
  );
};

export default ModelSelect;
