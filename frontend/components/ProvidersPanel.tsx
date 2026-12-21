import React, { useEffect, useState } from 'react';
import { Check, Loader2, Lock, Trash2 } from 'lucide-react';
import { apiService, ProviderKey } from '../services/api';
import ProviderLogo from './ProviderLogo';

/** The providers shown in the settings, in this order. */
export const PROVIDERS: { id: string; name: string; env: string; keysUrl: string }[] = [
  { id: 'openai', name: 'OpenAI', env: 'OPENAI_API_KEY', keysUrl: 'https://platform.openai.com/api-keys' },
  { id: 'anthropic', name: 'Anthropic', env: 'ANTHROPIC_API_KEY', keysUrl: 'https://console.anthropic.com/settings/keys' },
  { id: 'openrouter', name: 'OpenRouter', env: 'OPENROUTER_API_KEY', keysUrl: 'https://openrouter.ai/settings/keys' },
];

/** Whether some provider has a key, from the environment or saved here. */
export const anyProviderKey = (keys: ProviderKey[]) => keys.some((k) => k.source !== 'none');

interface Props {
  /** After a key is saved or removed: the models and the default change. */
  onChanged: () => void;
}

/** The keys of OpenAI, Anthropic and OpenRouter: saved encrypted on the server, shown only by their ends. */
const ProvidersPanel: React.FC<Props> = ({ onChanged }) => {
  const [keys, setKeys] = useState<ProviderKey[] | null>(null);
  const [error, setError] = useState<string | null>(null);

  const load = () => apiService.listProviderKeys().then(setKeys, (e) => setError((e as Error).message));
  useEffect(() => { load(); }, []);

  const replace = (updated: ProviderKey) => {
    setKeys((prev) => (prev ?? []).map((k) => (k.id === updated.id ? updated : k)));
    onChanged();
  };

  if (error) return <p className="text-xs text-red-400">{error}</p>;
  if (!keys) return <p className="text-xs text-gray-500">Loading…</p>;

  return (
    <div className="space-y-3">
      {!anyProviderKey(keys) && (
        <p className="text-xs text-amber-300 bg-amber-500/10 border border-amber-500/30 rounded-md px-3 py-2">
          No provider has a key yet. Add one below to start chatting.
        </p>
      )}
      {PROVIDERS.map((p) => {
        const key = keys.find((k) => k.id === p.id);
        return key ? <ProviderRow key={p.id} provider={p} value={key} onSaved={replace} /> : null;
      })}
      <p className="text-[11px] text-gray-500">
        Keys are encrypted on the server and never shown again, only their first and last characters. A key set by an
        environment variable wins and is changed there.
      </p>
    </div>
  );
};

const ProviderRow: React.FC<{ provider: (typeof PROVIDERS)[number]; value: ProviderKey; onSaved: (k: ProviderKey) => void }> = ({
  provider, value, onSaved,
}) => {
  const [draft, setDraft] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const fromEnv = value.source === 'env';

  const run = async (action: () => Promise<ProviderKey>) => {
    setBusy(true);
    setError(null);
    try {
      onSaved(await action());
      setDraft('');
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="rounded-lg border border-[#2d2d2d] bg-[#171717] p-3 space-y-2">
      <div className="flex items-center gap-2">
        <ProviderLogo id={provider.id} className="w-4 h-4 text-white" />
        <span className="text-sm font-semibold text-white">{provider.name}</span>
        <span className="ml-auto flex items-center gap-1.5 text-[11px]">
          {value.source === 'none' && <span className="text-gray-500">Not set</span>}
          {value.source === 'stored' && <><Check className="w-3 h-3 text-emerald-500" /><span className="text-emerald-400">Saved</span></>}
          {fromEnv && <><Lock className="w-3 h-3 text-sky-400" /><span className="text-sky-300">From {provider.env}</span></>}
        </span>
      </div>
      {value.masked_key && (
        <div className="flex items-center gap-2">
          <code className="flex-1 text-xs font-mono text-gray-300 bg-[#212121] border border-[#2d2d2d] rounded px-2 py-1.5">{value.masked_key}</code>
          {value.source === 'stored' && (
            <button type="button" disabled={busy} onClick={() => run(() => apiService.removeProviderKey(provider.id))}
              title="Remove the saved key" className="p-1.5 rounded text-gray-400 hover:text-red-400 hover:bg-[#2d2d2d] disabled:opacity-40">
              <Trash2 className="w-3.5 h-3.5" />
            </button>
          )}
        </div>
      )}
      {!fromEnv && (
        <form className="flex items-center gap-2" onSubmit={(e) => { e.preventDefault(); if (draft.trim()) run(() => apiService.saveProviderKey(provider.id, draft)); }}>
          <input
            type="password"
            value={draft}
            onChange={(e) => setDraft(e.target.value)}
            placeholder={value.source === 'stored' ? 'Replace the key' : `Paste your ${provider.name} key`}
            aria-label={`${provider.name} API key`}
            autoComplete="off"
            spellCheck={false}
            className="flex-1 min-w-0 bg-[#212121] border border-[#2d2d2d] rounded-md px-2 py-1.5 text-xs font-mono outline-none focus:ring-1 focus:ring-emerald-500"
          />
          <button type="submit" disabled={busy || !draft.trim()}
            className="flex items-center gap-1 px-3 py-1.5 rounded-md text-xs font-medium bg-emerald-600 text-white hover:bg-emerald-500 disabled:opacity-40">
            {busy && <Loader2 className="w-3 h-3 animate-spin" />}Save
          </button>
        </form>
      )}
      {error && <p className="text-[11px] text-red-400">{error}</p>}
      {value.source === 'none' && (
        <a href={provider.keysUrl} target="_blank" rel="noreferrer" className="inline-block text-[11px] text-emerald-500 hover:underline">
          Get a key from {provider.name}
        </a>
      )}
    </div>
  );
};

export default ProvidersPanel;
