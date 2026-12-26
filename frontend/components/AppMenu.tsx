import React, { useEffect, useRef, useState } from 'react';
import { AlertTriangle, LogOut, Menu, Settings } from 'lucide-react';
import { apiService } from '../services/api';
import { BuildVersion, builtAtLabel, frontendVersion, fromBackend, versionNotice } from '../services/version';

interface Props {
  onOpenSettings: () => void;
  /** Who signed in on the login page; null when the login is off (no FRONTEND_USER). */
  user: string | null;
}

/**
 * The menu in the top-left corner: the settings, signing out with the login on, and the running version at the bottom,
 * with the backend's when it differs (one of the two was not rebuilt).
 */
const AppMenu: React.FC<Props> = ({ onOpenSettings, user }) => {
  const [open, setOpen] = useState(false);
  // undefined: not asked yet; null: the backend did not answer
  const [backend, setBackend] = useState<BuildVersion | null | undefined>(undefined);
  const root = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!open || backend !== undefined) return;
    apiService.getVersion().then((v) => setBackend(fromBackend(v))).catch(() => setBackend(null));
  }, [open, backend]);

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
          <VersionFooter front={frontendVersion} notice={versionNotice(frontendVersion, backend ?? null)} />
        </div>
      )}
    </div>
  );
};

const VersionFooter: React.FC<{ front: BuildVersion; notice: BuildVersion | null }> = ({ front, notice }) => {
  const built = builtAtLabel(front.builtAt);
  const backBuilt = notice && builtAtLabel(notice.builtAt);
  return (
    <div className="mt-1 border-t border-[#2d2d2d] px-3 pt-2 pb-1.5 text-[11px] text-gray-500" aria-label="Version">
      <p>Agent Server v{front.version}</p>
      {built && <p>built {built}</p>}
      {notice && (
        <div role="status" className="mt-1.5 rounded border border-amber-500/40 bg-amber-500/10 px-2 py-1.5 text-amber-200">
          <p className="flex items-center gap-1.5 font-medium">
            <AlertTriangle className="w-3 h-3 shrink-0" />backend v{notice.version}
          </p>
          {backBuilt && <p>built {backBuilt}</p>}
          <p className="mt-1 text-amber-200/80">The frontend and the backend are on different versions: one of them was not rebuilt.</p>
        </div>
      )}
    </div>
  );
};

export default AppMenu;
