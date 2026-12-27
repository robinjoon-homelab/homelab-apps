import { BrowserRouter, Link, NavLink, Route, Routes, useLocation } from 'react-router';
import type { Backend } from '../../../../application/backend';
import { BackendProvider } from '../common/BackendContext';
import { ErrorBoundary } from '../common/ErrorBoundary';
import { Icon } from '../common/Icon';
import { Empty, usePageTitle } from '../common/parts';
import { SessionProvider, useSession } from '../common/session';
import { chooseTheme, useTheme } from '../common/theme';
import { ConnectionsPage } from '../connections/ConnectionsPage';
import { FlowPage } from '../flow/FlowPage';
import { VersionsPage } from '../flow/VersionsPage';
import { HomePage } from '../home/HomePage';
import { KitPage } from '../kit/KitPage';
import { SpacePage } from '../space/SpacePage';

export function App({ backend }: { readonly backend: Backend }) {
  return (
    <BackendProvider backend={backend}>
      <SessionProvider>
        <BrowserRouter>
          <AppRoutes />
        </BrowserRouter>
      </SessionProvider>
    </BackendProvider>
  );
}

/** 주소를 더하면 서버의 config/WebPageConfig.kt에도 더한다. 서버가 모르는 주소는 새로 고칠 때 404가 된다. */
export function AppRoutes() {
  const { pathname } = useLocation();
  return (
    <>
      <Header />
      <SignedOutStrip />
      <main id="content" tabIndex={-1}>
        <ErrorBoundary place={pathname}>
          <Routes>
            <Route path="/" element={<HomePage />} />
            <Route path="/spaces/:slug" element={<SpacePage />} />
            <Route path="/spaces/:slug/kit" element={<KitPage />} />
            <Route path="/flows/:id" element={<FlowPage />} />
            <Route path="/flows/:id/versions" element={<VersionsPage />} />
            <Route path="/connections" element={<ConnectionsPage />} />
            <Route path="*" element={<UnknownPage />} />
          </Routes>
        </ErrorBoundary>
      </main>
    </>
  );
}

function Header() {
  const { login } = useSession();
  const theme = useTheme();
  const other = theme === 'dark' ? 'light' : 'dark';
  return (
    <header className="top">
      <a
        className="skip"
        href="#content"
        onClick={(event) => {
          // 주소에 #이 붙으면 방문 기록에 남긴 지나온 길을 잃는다.
          event.preventDefault();
          document.getElementById('content')?.focus();
        }}
      >
        본문으로 바로 가기
      </a>
      <Link className="brand" to="/">
        화면 흐름
      </Link>
      <nav aria-label="주요 메뉴">
        <NavLink to="/" end>
          스페이스
        </NavLink>
        <NavLink to="/connections">연결</NavLink>
      </nav>
      <div className="top-end">
        {login !== undefined && (
          <a className="login" href="/login" title="로그인 정보와 로그아웃" aria-label={`${login}, 로그아웃`}>
            <Icon name="user" size={18} />
            <span>{login}</span>
          </a>
        )}
        <button
          type="button"
          className="plain square"
          aria-label={other === 'dark' ? '어두운 화면으로 바꾸기' : '밝은 화면으로 바꾸기'}
          title={other === 'dark' ? '어둡게' : '밝게'}
          onClick={() => chooseTheme(other)}
        >
          <Icon name={other === 'dark' ? 'moon' : 'sun'} size={18} />
        </button>
      </div>
    </header>
  );
}

function SignedOutStrip() {
  const { login, signedOut } = useSession();
  // 처음부터 로그인하지 않았으면 지킬 것이 없다. 화면 가운데의 안내만으로 충분하다.
  if (!signedOut || login === undefined) return null;
  return (
    <p className="strip" role="alert">
      <span>
        로그인이 끝났습니다. 쓰던 댓글은 이 화면에 그대로 있습니다.{' '}
        <a href="/login" target="_blank" rel="noreferrer">
          새 탭에서 로그인
        </a>
        한 뒤 이어서 쓰세요.
      </span>
    </p>
  );
}

function UnknownPage() {
  usePageTitle('찾을 수 없음');
  return (
    <Empty title="없는 주소입니다">
      <p>
        <Link to="/">스페이스 목록으로</Link>
      </p>
    </Empty>
  );
}
