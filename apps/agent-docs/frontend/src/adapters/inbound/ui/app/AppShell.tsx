import { useCallback, useMemo, useState } from 'react';
import { Outlet, useMatch } from 'react-router';
import { useServices } from '../../../../config/ServicesContext';
import { Drawer } from '../common/Drawer';
import { Icon } from '../common/Icon';
import { ThemeToggle } from '../common/ThemeToggle';
import { useHotkey } from '../hooks/useHotkey';
import { useLoad } from '../hooks/useLoad';
import { useMediaQuery } from '../hooks/useMediaQuery';
import { CommandPalette } from './CommandPalette';
import { NewDocumentDialog } from './NewDocumentDialog';
import type { Shell } from './ShellContext';
import { ShellProvider } from './ShellContext';
import { Sidebar } from './Sidebar';

/**
 * Below 1024px the sidebar opens as a modal drawer from the top bar.
 */
export function AppShell() {
  const services = useServices();
  const spaceMatch = useMatch('/s/:space/*');
  const currentSlug = spaceMatch?.params.space ?? null;
  const narrow = useMediaQuery('(max-width: 1023px)');
  const [collapsed, setCollapsed] = useState(false);
  const [railCollapsed, setRailCollapsed] = useState(false);
  const [overlayOpen, setOverlayOpen] = useState(false);
  const [paletteOpen, setPaletteOpen] = useState(false);
  const [treeVersion, setTreeVersion] = useState(0);
  const [barSlot, setBarSlot] = useState<HTMLDivElement | null>(null);
  const [newDocument, setNewDocument] = useState<{
    spaceSlug: string;
    path: string;
    initialTemplateId?: string;
  } | null>(null);
  const spaces = useLoad('spaces', () => services.spaces.list());
  const [lastSlug, setLastSlug] = useState(currentSlug);
  if (currentSlug !== null && currentSlug !== lastSlug) setLastSlug(currentSlug);

  useHotkey({ key: 'k', mod: true }, () => setPaletteOpen(true));

  const refreshTree = useCallback(() => setTreeVersion((value) => value + 1), []);
  const openPalette = useCallback(() => setPaletteOpen(true), []);
  const openNewDocument = useCallback(
    (spaceSlug: string, path = '', initialTemplateId?: string) =>
      setNewDocument({ spaceSlug, path, initialTemplateId }),
    [],
  );
  const shell: Shell = useMemo(
    () => ({
      spaces: spaces.state === 'ready' ? spaces.data : null,
      currentSpaceSlug: lastSlug,
      refreshSpaces: spaces.reload,
      refreshTree,
      treeVersion,
      openPalette,
      openNewDocument,
      railCollapsed,
      setRailCollapsed,
      barSlot,
    }),
    [
      spaces.state,
      spaces.data,
      spaces.reload,
      lastSlug,
      refreshTree,
      treeVersion,
      openPalette,
      openNewDocument,
      railCollapsed,
      barSlot,
    ],
  );

  const classes = ['app-shell'];
  if (!narrow && collapsed) classes.push('sidebar-collapsed');
  const sidebar = (
    <Sidebar
      currentSlug={currentSlug}
      treeVersion={treeVersion}
      onCollapse={() => (narrow ? setOverlayOpen(false) : setCollapsed(true))}
      onNavigate={() => setOverlayOpen(false)}
    />
  );

  return (
    <ShellProvider shell={shell}>
      <div className={classes.join(' ')}>
        {narrow ? (
          <Drawer
            label="탐색"
            className="navigation-drawer"
            open={overlayOpen}
            onClose={() => setOverlayOpen(false)}
          >
            {sidebar}
          </Drawer>
        ) : (
          sidebar
        )}
        <main className="app-main" key={currentSlug ?? 'root'}>
          {narrow || collapsed ? (
            <div className="mobile-bar" style={narrow ? undefined : { display: 'flex' }}>
              <button
                type="button"
                className="icon-btn"
                aria-label="사이드바 열기"
                aria-expanded={narrow && overlayOpen}
                aria-haspopup={narrow ? 'dialog' : undefined}
                onClick={() => (narrow ? setOverlayOpen(true) : setCollapsed(false))}
              >
                <Icon name="menu" />
              </button>
              <span className="mobile-brand">Agent Docs</span>
              <button type="button" className="icon-btn" aria-label="검색" onClick={openPalette}>
                <Icon name="search" />
              </button>
              <ThemeToggle />
              {/* Only the narrow bar stays on screen while scrolling; the folded-sidebar bar scrolls away. */}
              {narrow ? <div ref={setBarSlot} className="mobile-bar-slot" /> : null}
            </div>
          ) : null}
          <Outlet />
        </main>
      </div>
      <CommandPalette open={paletteOpen} onClose={() => setPaletteOpen(false)} />
      {newDocument === null ? null : (
        <NewDocumentDialog
          spaceSlug={newDocument.spaceSlug}
          initialPath={newDocument.path}
          initialTemplateId={newDocument.initialTemplateId}
          onClose={() => setNewDocument(null)}
          onCreated={refreshTree}
        />
      )}
    </ShellProvider>
  );
}
