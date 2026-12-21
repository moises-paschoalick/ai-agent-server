import React, { useEffect, useRef, useState } from 'react';
import { LogOut, Menu, Settings } from 'lucide-react';
import { apiService } from '../services/api';

interface Props {
  onOpenSettings: () => void;
  /** Who signed in on the login page; null when the login is off (no FRONTEND_USER). */
  user: string | null;
}

/** The menu in the top-left corner: the settings and, with the login on, signing out. */
const AppMenu: React.FC<Props> = ({ onOpenSettings, user }) => {
  const [open, setOpen] = useState(false);
  const root = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!open) return;
    const close = (e: MouseEvent | KeyboardEvent) => {
      if (e instanceof KeyboardEvent ? e.key === 'Escape' : !root.current?.contains(e.target as Node)) setOpen(false);
    };
    document.addEventListener('mousedown', close);
    document.addEventListener('keydown', close);
    return () => {
      document.removeEventListener('mousedown', close);
      document.removeEventListener('keydown', close);
    };
  }, [open]);

  const item = 'w-full flex items-center gap-2.5 px-3 py-2 text-sm text-left text-gray-200 hover:bg-[#2d2d2d] rounded-md';

  return (
    <div ref={root} className="relative">
      <button
        type="button"
        onClick={() => setOpen((o) => !o)}
        title="Menu"
        aria-haspopup="menu"
        aria-expanded={open}
        className="p-1.5 rounded transition text-gray-300 hover:bg-[#2d2d2d] hover:text-white"
      >
        <Menu className="w-5 h-5" />
      </button>
      {open && (
        <div role="menu" className="absolute left-0 top-full mt-2 z-50 w-56 rounded-lg border border-[#2d2d2d] bg-[#1a1a1a] p-1 shadow-xl">
          {user && <p className="px-3 pt-2 pb-1.5 text-[11px] text-gray-500 truncate">Signed in as <span className="text-gray-300">{user}</span></p>}
          <button role="menuitem" className={item} onClick={() => { setOpen(false); onOpenSettings(); }}>
            <Settings className="w-4 h-4 text-gray-400" />Settings
          </button>
          {user && (
            <button role="menuitem" className={item}
              onClick={() => apiService.logout().finally(() => window.location.assign('/login.html'))}>
              <LogOut className="w-4 h-4 text-gray-400" />Sign out
            </button>
          )}
        </div>
      )}
    </div>
  );
};

export default AppMenu;
