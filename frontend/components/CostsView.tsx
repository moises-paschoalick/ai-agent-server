import React, { useEffect, useState } from 'react';
import { ArrowLeft, Info, Loader2, RefreshCw } from 'lucide-react';
import { AssistantSummary, CostGroup, CostTotals, Thread, UsageCosts } from '../types';
import { apiService } from '../services/api';
import { embeddingUse, formatCost, formatTokens, startOfToday } from '../services/mappers';

interface CostsViewProps {
  assistants: AssistantSummary[];
  /** Thread names for the table by thread; a thread not listed shows its id. */
  threads: Thread[];
  onBack: () => void;
  onOpenThread: (threadId: string) => void;
  onError: (message: string) => void;
}

type Period = 'today' | '7d' | '30d';

const PERIODS: { id: Period; label: string }[] = [
  { id: 'today', label: 'Today' },
  { id: '7d', label: '7 days' },
  { id: '30d', label: '30 days' },
];

function since(period: Period): string {
  if (period === 'today') return startOfToday();
  const days = period === '7d' ? 7 : 30;
  return new Date(Date.now() - days * 24 * 60 * 60 * 1000).toISOString();
}

const Card: React.FC<{ label: string; value: string; hint?: string }> = ({ label, value, hint }) => (
  <div className="rounded-lg border border-[#2d2d2d] bg-[#171717] p-4" title={hint}>
    <p className="text-[11px] uppercase tracking-wider text-gray-500">{label}</p>
    <p className="mt-1 text-xl font-semibold text-white font-mono">{value}</p>
  </div>
);

function costLabel(t: CostTotals): string {
  return (t.unpriced_calls > 0 ? '~' : '') + formatCost(t.cost_usd);
}

const Table: React.FC<{
  title: string;
  groups: CostGroup[];
  label: (id: string | null) => string;
  onOpen?: (id: string) => void;
  note?: string;
  /** False for embeddings, which have only input. */
  split?: boolean;
}> = ({ title, groups, label, onOpen, note, split = true }) => (
  <section className="rounded-lg border border-[#2d2d2d] bg-[#171717]">
    <h2 className="px-4 py-3 text-sm font-semibold text-white border-b border-[#2d2d2d]">
      {title}
      {note && <span className="mt-0.5 block text-xs font-normal text-gray-500">{note}</span>}
    </h2>
    {groups.length === 0 ? (
      <p className="px-4 py-6 text-center text-xs text-gray-500">Nothing in this period.</p>
    ) : (
      <table className="w-full text-xs">
        <thead className="text-gray-500">
          <tr className="text-left">
            <th className="px-4 py-2 font-medium">Name</th>
            <th className="px-2 py-2 font-medium text-right">Cost</th>
            {split && <th className="px-2 py-2 font-medium text-right">Input</th>}
            {split && <th className="px-2 py-2 font-medium text-right">Output</th>}
            <th className="px-2 py-2 font-medium text-right">Tokens</th>
            <th className="px-2 py-2 font-medium text-right" title="Average cost per 1M tokens">Per 1M</th>
            <th className="px-4 py-2 font-medium text-right">Calls</th>
          </tr>
        </thead>
        <tbody className="font-mono text-gray-300">
          {groups.map((g) => (
            <tr key={String(g.id)} className="border-t border-[#2d2d2d]">
              <td className="px-4 py-2 font-sans max-w-[16rem] truncate" title={g.id ?? undefined}>
                {onOpen && g.id ? (
                  <button onClick={() => onOpen(g.id!)} className="text-emerald-400 hover:underline truncate max-w-full">
                    {label(g.id)}
                  </button>
                ) : (
                  label(g.id)
                )}
              </td>
              <td className="px-2 py-2 text-right text-white" title={g.unpriced_calls > 0 ? `${g.unpriced_calls} calls without a known price` : undefined}>
                {costLabel(g)}
              </td>
              {split && <td className="px-2 py-2 text-right">{formatCost(g.input_cost_usd)}</td>}
              {split && <td className="px-2 py-2 text-right">{formatCost(g.output_cost_usd)}</td>}
              <td className="px-2 py-2 text-right">{formatTokens(g.prompt_tokens + g.completion_tokens)}</td>
              <td className="px-2 py-2 text-right">{g.cost_per_million_tokens === null ? '–' : formatCost(g.cost_per_million_tokens)}</td>
              <td className="px-4 py-2 text-right">{g.calls}</td>
            </tr>
          ))}
        </tbody>
      </table>
    )}
  </section>
);

/** What the model calls cost (FinOps for AI): totals of a period and the same sums by model, thread and assistant. */
const CostsView: React.FC<CostsViewProps> = ({ assistants, threads, onBack, onOpenThread, onError }) => {
  const [period, setPeriod] = useState<Period>('30d');
  const [costs, setCosts] = useState<UsageCosts | null>(null);
  const [loading, setLoading] = useState(false);
  const [reloads, setReloads] = useState(0);

  useEffect(() => {
    let alive = true;
    setLoading(true);
    apiService
      .getUsageCosts({ since: since(period) })
      .then((c) => alive && setCosts(c))
      .catch((e) => alive && onError(`Could not load the costs: ${(e as Error).message}`))
      .finally(() => alive && setLoading(false));
    return () => {
      alive = false;
    };
  }, [period, reloads]);

  const total = costs?.total;
  // Missing in the answer of an older backend
  const embeddings = costs?.embeddings;
  const assistantName = (id: string | null) =>
    id === null ? 'No assistant' : assistants.find((a) => a.id === id)?.name || id;
  const threadName = (id: string | null) => (id === null ? 'No thread' : threads.find((t) => t.conversation_id === id)?.name || id);

  return (
    <div className="flex-1 flex flex-col min-w-0 text-gray-200 overflow-y-auto">
      <header className="h-14 shrink-0 flex items-center justify-between px-6 border-b border-[#2d2d2d] bg-[#111]">
        <button onClick={onBack} className="inline-flex items-center gap-2 text-sm text-gray-400 hover:text-white">
          <ArrowLeft className="w-4 h-4" />Chat
        </button>
        <h1 className="text-sm font-semibold text-white">Costs</h1>
        <div className="flex items-center gap-1">
          {PERIODS.map((p) => (
            <button
              key={p.id}
              onClick={() => setPeriod(p.id)}
              aria-pressed={period === p.id}
              className={`rounded-full px-3 py-1 text-xs transition ${period === p.id ? 'bg-emerald-500/20 text-emerald-300' : 'text-gray-400 hover:bg-[#2d2d2d]'}`}
            >
              {p.label}
            </button>
          ))}
          <button onClick={() => setReloads((n) => n + 1)} title="Reload" className="ml-1 p-1.5 rounded text-gray-400 hover:bg-[#2d2d2d]">
            {loading ? <Loader2 className="w-3.5 h-3.5 animate-spin" /> : <RefreshCw className="w-3.5 h-3.5" />}
          </button>
        </div>
      </header>

      <main className="mx-auto w-full max-w-6xl space-y-4 p-6">
        <p className="flex items-start gap-2 text-xs text-gray-500">
          <Info className="mt-0.5 h-3.5 w-3.5 shrink-0" />
          <span>
            Estimated at the models' public prices (OpenRouter) when each call was made; your provider's bill may differ.
            Transcription, speech and image generation are not counted.
            {costs?.store === 'memory' && (
              <span className="text-amber-300/80">
                {' '}The server keeps the audit in memory (AGENT_STORE=memory): these totals cover only its last events.
              </span>
            )}
          </span>
        </p>

        {total && total.calls === 0 ? (
          <p className="py-16 text-center text-sm text-gray-500">$0 · No model calls in this period.</p>
        ) : (
          total && (
            <>
              <div className="grid grid-cols-2 gap-3 md:grid-cols-4">
                <Card
                  label="Total"
                  value={costLabel(total)}
                  hint={total.unpriced_calls > 0 ? `Partial: ${total.unpriced_calls} calls had no known price` : undefined}
                />
                <Card label="Input / output" value={`${formatCost(total.input_cost_usd)} / ${formatCost(total.output_cost_usd)}`} />
                <Card
                  label="Tokens"
                  value={formatTokens(total.prompt_tokens + total.completion_tokens)}
                  hint={`${formatTokens(total.prompt_tokens)} input + ${formatTokens(total.completion_tokens)} output`}
                />
                <Card
                  label="Per 1M tokens"
                  value={total.cost_per_million_tokens === null ? '–' : formatCost(total.cost_per_million_tokens)}
                  hint="Average cost of 1M tokens, over the calls with a known price"
                />
              </div>
              <p className="text-xs text-gray-500">
                {total.calls} model calls
                {total.unpriced_calls > 0 && `, ${total.unpriced_calls} without a known price (their tokens count, their cost does not)`}
              </p>
              <Table title="By model" groups={costs!.by_model} label={(id) => id ?? 'Unknown'} />
              {embeddings && embeddings.total.calls > 0 && (
                <Table
                  title="Embeddings"
                  note={`Documents and searches of the knowledge bases: ${costLabel(embeddings.total)}, ${formatTokens(embeddings.total.prompt_tokens)} tokens. Already in the total above.`}
                  groups={embeddings.by_operation}
                  label={embeddingUse}
                  split={false}
                />
              )}
              <Table title="By thread" groups={costs!.by_thread} label={threadName} onOpen={onOpenThread} />
              <Table title="By assistant" groups={costs!.by_assistant} label={assistantName} />
            </>
          )
        )}
      </main>
    </div>
  );
};

export default CostsView;
