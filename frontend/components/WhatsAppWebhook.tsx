import React, { useState } from 'react';
import { Check, Copy, RefreshCw, Webhook } from 'lucide-react';
import { Channel } from '../types';
import { apiService } from '../services/api';
import { isLocalOrigin, webhookState } from '../services/flow';
import { useConfirm } from './ConfirmDialog';

interface WhatsAppWebhookProps {
  channel: Channel;
  onChanged: (channel: Channel) => void;
  onError: (message: string) => void;
}

const small = 'inline-flex items-center gap-1 px-2 py-1 text-xs rounded border border-[#3d3d3d] text-gray-300 hover:text-white hover:border-emerald-500/50 disabled:opacity-50';

const Copyable: React.FC<{ label: string; value: string; children?: React.ReactNode }> = ({ label, value, children }) => {
  const [copied, setCopied] = useState(false);
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(value);
      setCopied(true);
      setTimeout(() => setCopied(false), 1500);
    } catch {
      // no clipboard outside https and localhost: the value can be selected
    }
  };
  return (
    <div className="flex items-center gap-2 min-w-0">
      <span className="w-24 shrink-0 text-xs text-gray-500">{label}</span>
      <code className="flex-1 min-w-0 px-2 py-1 rounded bg-[#212121] border border-[#2d2d2d] text-xs text-gray-200 break-all select-all">{value}</code>
      <button type="button" className={small} onClick={copy} aria-label={`Copy ${label.toLowerCase()}`}>
        {copied ? <Check className="w-3.5 h-3.5 text-emerald-400" /> : <Copy className="w-3.5 h-3.5" />}{copied ? 'Copied' : 'Copy'}
      </button>
      {children}
    </div>
  );
};

/** What the operator pastes in Meta's panel, and whether Meta has already called. Open until it has. */
const WhatsAppWebhook: React.FC<WhatsAppWebhookProps> = ({ channel, onChanged, onError }) => {
  const [isBusy, setIsBusy] = useState(false);
  const confirm = useConfirm();
  const whatsapp = channel.whatsapp!;
  const state = webhookState(whatsapp);

  const replace = async () => {
    if (!(await confirm.ask({
      title: 'Create another verify token?',
      message: <>Meta can no longer verify the webhook with the current one. A webhook already verified keeps working.</>,
      confirmLabel: 'Create another', danger: false,
    }))) return;
    setIsBusy(true);
    try {
      onChanged(await apiService.newVerifyToken(channel.id));
    } catch (err) {
      onError(err instanceof Error && err.message ? err.message : 'Failed to create another verify token.');
    } finally {
      setIsBusy(false);
    }
  };

  return (
    <details open={!state.called} className="shrink-0 border-b border-[#2d2d2d] bg-[#111] px-6 py-2">
      {confirm.dialog}
      <summary className="cursor-pointer text-xs text-gray-400 hover:text-white">
        <Webhook className="inline w-3.5 h-3.5 mr-1.5 -mt-0.5" />Webhook · <span className={state.called ? 'text-emerald-400' : 'text-amber-400'}>{state.text}</span>
      </summary>
      <div className="mt-2 space-y-2">
        <Copyable label="Callback URL" value={`${window.location.origin}${whatsapp.webhook_path}`} />
        <Copyable label="Verify token" value={whatsapp.verify_token}>
          <button type="button" className={small} onClick={replace} disabled={isBusy}><RefreshCw className="w-3.5 h-3.5" />New</button>
        </Copyable>
        <p className="text-xs text-gray-500">
          In Meta's panel, open WhatsApp, Configuration, paste both and subscribe to the <code className="text-gray-300">messages</code> field.
          {isLocalOrigin(window.location.origin) && (
            <span className="text-amber-400"> Meta only calls a public https address: replace {window.location.origin} by the one of your domain or tunnel.</span>
          )}
        </p>
      </div>
    </details>
  );
};

export default WhatsAppWebhook;
