import React from 'react';
import { ArrowLeft, Database } from 'lucide-react';
import DatabasesView from './DatabasesView';

/** Databases from the chat header: the same table viewer as in the run workspace of a channel, on a page of its own. */
const DatabasesPage: React.FC<{ onBack: () => void; onError: (message: string) => void }> = ({ onBack, onError }) => (
  <div className="flex-1 flex flex-col min-w-0 min-h-0 text-gray-200">
    <header className="h-14 shrink-0 flex items-center justify-between px-6 border-b border-[#2d2d2d] bg-[#111]">
      <button onClick={onBack} className="inline-flex items-center gap-2 text-sm text-gray-400 hover:text-white">
        <ArrowLeft className="w-4 h-4" />Chat
      </button>
      <h1 className="flex items-center gap-2 text-sm font-semibold text-white">
        <Database className="w-4 h-4 text-violet-300" />Databases
      </h1>
      <span className="text-xs text-gray-500">Connections shared with the flows</span>
    </header>
    <DatabasesView onError={onError} />
  </div>
);

export default DatabasesPage;
