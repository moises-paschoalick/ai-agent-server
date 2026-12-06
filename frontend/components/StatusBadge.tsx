import React from 'react';
import { Tone, toneOf } from '../services/flow';

const COLORS: Record<Tone, string> = {
  ok: 'bg-emerald-500/15 text-emerald-300 border-emerald-500/40',
  active: 'bg-sky-500/15 text-sky-300 border-sky-500/40',
  error: 'bg-red-500/15 text-red-300 border-red-500/40',
  idle: 'bg-[#2d2d2d] text-gray-400 border-[#3d3d3d]',
};

/** The state in text; the color only reinforces it. */
const StatusBadge: React.FC<{ status: string }> = ({ status }) => (
  <span className={`inline-block px-1.5 py-0.5 rounded border text-[11px] font-mono whitespace-nowrap ${COLORS[toneOf(status)]}`}>{status}</span>
);

export default StatusBadge;
