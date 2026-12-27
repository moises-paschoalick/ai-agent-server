import React, { useCallback, useEffect, useRef, useState } from 'react';
import { AlertTriangle } from 'lucide-react';

export interface ConfirmOptions {
  title: string;
  message: React.ReactNode;
  /** Text of the button that goes ahead, e.g. Discard or Delete. */
  confirmLabel: string;
  cancelLabel?: string;
  /** Red button for what loses data or cannot be undone (default true). */
  danger?: boolean;
}

/**
 * An in-app confirmation instead of window.confirm: `ask` resolves true when the user goes ahead; Esc, the backdrop
 * and Cancel resolve false. Render `dialog` once in the component.
 */
export function useConfirm(): { ask: (options: ConfirmOptions) => Promise<boolean>; dialog: React.ReactNode } {
  const [options, setOptions] = useState<ConfirmOptions | null>(null);
  const resolver = useRef<((ok: boolean) => void) | null>(null);

  const ask = useCallback((next: ConfirmOptions) => {
    resolver.current?.(false);
    setOptions(next);
    return new Promise<boolean>((resolve) => { resolver.current = resolve; });
  }, []);
  const answer = useCallback((ok: boolean) => {
    resolver.current?.(ok);
    resolver.current = null;
    setOptions(null);
  }, []);
  useEffect(() => () => resolver.current?.(false), []);

  return { ask, dialog: options && <ConfirmDialog options={options} onAnswer={answer} /> };
}

const ConfirmDialog: React.FC<{ options: ConfirmOptions; onAnswer: (ok: boolean) => void }> = ({ options, onAnswer }) => {
  const confirmRef = useRef<HTMLButtonElement>(null);
  const danger = options.danger ?? true;
  useEffect(() => {
    confirmRef.current?.focus();
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') { e.stopPropagation(); onAnswer(false); }
    };
    window.addEventListener('keydown', onKey, true);
    return () => window.removeEventListener('keydown', onKey, true);
  }, [onAnswer]);

  return (
    <div className="fixed inset-0 z-[60] flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm" onMouseDown={() => onAnswer(false)}>
      <div role="alertdialog" aria-modal="true" aria-labelledby="confirm-title" aria-describedby="confirm-message"
           onMouseDown={(e) => e.stopPropagation()}
           className="w-full max-w-md rounded-xl border border-[#2d2d2d] bg-[#1a1a1a] shadow-2xl">
        <div className="flex gap-3 p-5">
          <div className={`shrink-0 w-9 h-9 rounded-full flex items-center justify-center ${danger ? 'bg-red-500/15 text-red-400' : 'bg-amber-500/15 text-amber-300'}`}>
            <AlertTriangle className="w-[18px] h-[18px]" />
          </div>
          <div className="min-w-0">
            <h2 id="confirm-title" className="text-sm font-semibold text-white">{options.title}</h2>
            <div id="confirm-message" className="mt-1.5 text-sm text-gray-400 break-words">{options.message}</div>
          </div>
        </div>
        <div className="flex justify-end gap-2 px-5 py-3 border-t border-[#2d2d2d] bg-[#151515] rounded-b-xl">
          <button type="button" onClick={() => onAnswer(false)} className="px-4 py-1.5 rounded-md text-sm text-gray-300 hover:text-white hover:bg-[#2d2d2d]">
            {options.cancelLabel ?? 'Cancel'}
          </button>
          <button ref={confirmRef} type="button" onClick={() => onAnswer(true)}
                  className={`px-4 py-1.5 rounded-md text-sm font-medium text-white ${danger ? 'bg-red-600 hover:bg-red-500' : 'bg-emerald-600 hover:bg-emerald-500'}`}>
            {options.confirmLabel}
          </button>
        </div>
      </div>
    </div>
  );
};
