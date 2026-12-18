import React, { useEffect, useMemo, useState } from 'react';
import { ArrowDown, ArrowUp, KeyRound, X } from 'lucide-react';
import { cellText } from '../services/databases';
import type { DbCell } from '../types';


const ValuePanel: React.FC<{ column: string; value: unknown; cut: boolean; onClose: () => void }> = ({ column, value, cut, onClose }) => (
  <div className="border-t border-[#2d2d2d] bg-[#141414] p-3 max-h-64 flex flex-col">
    <div className="flex items-center gap-2 mb-1.5">
      <span className="text-xs font-mono text-gray-300">{column}</span>
      {cut && <span className="text-[11px] text-amber-400">cut by the server at 10 000 characters</span>}
      <button onClick={onClose} aria-label="Close value" className="ml-auto p-1 rounded text-gray-500 hover:text-white"><X className="w-3.5 h-3.5" /></button>
    </div>
    <pre className="flex-1 overflow-auto text-xs font-mono text-gray-200 whitespace-pre-wrap break-all">
      {value !== null && typeof value === 'object' ? JSON.stringify(value, null, 2) : cellText(value)}
    </pre>
  </div>
);

/** Rows in a grid: a click on a cell shows its whole value, cells cut by the server are marked. */
const Grid: React.FC<{
  columns: string[];
  rows: Record<string, unknown>[];
  truncatedCells: DbCell[];
  firstRow?: number;
  orderBy?: string | null;
  direction?: 'asc' | 'desc';
  onSort?: (column: string) => void;
  keys?: Set<string>;
}> = ({ columns, rows, truncatedCells, firstRow = 0, orderBy, direction, onSort, keys }) => {
  const [shown, setShown] = useState<{ row: number; column: string } | null>(null);
  const cut = useMemo(() => new Set(truncatedCells.map((c) => `${c.row}:${c.column}`)), [truncatedCells]);
  useEffect(() => setShown(null), [rows]);
  return (
    <div className="flex-1 min-h-0 flex flex-col">
      <div className="flex-1 min-h-0 overflow-auto">
        <table className="text-xs font-mono border-collapse">
          <thead className="sticky top-0 bg-[#1a1a1a] z-10">
            <tr>
              <th className="px-2 py-1.5 text-right text-gray-600 font-normal border-b border-[#2d2d2d]">#</th>
              {columns.map((c) => (
                <th key={c} className="px-2 py-1.5 text-left font-medium text-gray-300 border-b border-l border-[#2d2d2d] whitespace-nowrap">
                  {onSort ? (
                    <button onClick={() => onSort(c)} className="inline-flex items-center gap-1 hover:text-white" title={`Order by ${c}`}>
                      {keys?.has(c) && <KeyRound className="w-3 h-3 text-amber-400" />}
                      {c}
                      {orderBy === c && (direction === 'desc' ? <ArrowDown className="w-3 h-3" /> : <ArrowUp className="w-3 h-3" />)}
                    </button>
                  ) : c}
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {rows.map((row, i) => (
              <tr key={i} className="hover:bg-[#1c1c1c]">
                <td className="px-2 py-1 text-right text-gray-600 border-b border-[#232323]">{firstRow + i + 1}</td>
                {columns.map((c) => {
                  const value = row[c];
                  const isCut = cut.has(`${i}:${c}`);
                  const active = shown?.row === i && shown.column === c;
                  return (
                    <td key={c} className={`border-b border-l border-[#232323] max-w-[20rem] ${active ? 'bg-emerald-500/10' : ''}`}>
                      <button
                        onClick={() => setShown({ row: i, column: c })}
                        className={`block w-full text-left px-2 py-1 truncate ${value === null ? 'text-gray-600 italic' : 'text-gray-200'}`}
                        title={isCut ? 'Cut by the server: click to see what arrived' : undefined}
                      >
                        {cellText(value)}{isCut && <span className="text-amber-400"> …</span>}
                      </button>
                    </td>
                  );
                })}
              </tr>
            ))}
          </tbody>
        </table>
        {rows.length === 0 && <p className="px-4 py-8 text-center text-xs text-gray-500">No rows.</p>}
      </div>
      {shown && rows[shown.row] && (
        <ValuePanel column={shown.column} value={rows[shown.row][shown.column]} cut={cut.has(`${shown.row}:${shown.column}`)} onClose={() => setShown(null)} />
      )}
    </div>
  );
};


export default Grid;
