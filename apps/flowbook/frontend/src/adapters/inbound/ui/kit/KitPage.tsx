import { useEffect } from 'react';
import { Link, useLocation, useNavigate, useParams, useSearchParams } from 'react-router';
import type { Kit, KitVersion } from '../../../../domain/kit/kit';
import { useBackend } from '../common/BackendContext';
import { Empty, Ready, usePageTitle } from '../common/parts';
import { plain, useResource } from '../common/useResource';
import { preparedKit } from '../look/preparedKit';
import { PartCard } from './PartCard';
import { TokenList } from './TokenList';

function versionFrom(text: string | null): KitVersion | undefined {
  if (text === null) return undefined;
  return text === 'draft' || !/^\d+$/.test(text) ? 'draft' : Number(text);
}

export function KitPage() {
  const { slug = '' } = useParams();
  const [params] = useSearchParams();
  const backend = useBackend();
  const version = versionFrom(params.get('version'));
  const space = useResource(
    `space ${slug}`,
    plain(() => backend.space(slug)),
  );
  const kit = useResource(
    `kit ${slug} ${version ?? 'latest'}`,
    plain(() => backend.kit(slug, version)),
  );
  const name = space.loaded.state === 'ready' ? space.loaded.value.name : slug;
  const address = `/spaces/${encodeURIComponent(slug)}`;
  usePageTitle(`${name} 디자인 시스템`);
  const unpublished =
    version === undefined && kit.loaded.state === 'failed' && kit.loaded.kind === 'notFound';
  return (
    <div className="page wide">
      <nav aria-label="현재 위치" className="crumbs">
        <Link to="/">스페이스</Link>
        <Link to={address}>{name}</Link>
      </nav>
      <h1>디자인 시스템</h1>
      {unpublished ? (
        <Empty title="발행한 버전이 없습니다">
          <p>
            <Link to={`${address}/kit?version=draft`}>초안 보기</Link>
          </p>
        </Empty>
      ) : (
        <Ready resource={kit} what="디자인 시스템">
          {(value) => <KitContent key={String(value.version)} kit={value} address={`${address}/kit`} />}
        </Ready>
      )}
    </div>
  );
}

function KitContent({ kit, address }: { readonly kit: Kit; readonly address: string }) {
  const prepared = preparedKit(kit);
  const { hash } = useLocation();
  // 값을 받은 뒤에 그려지므로 브라우저가 주소의 부품으로 스스로 가지 못한다.
  useEffect(() => {
    if (hash !== '') document.getElementById(decodeURIComponent(hash.slice(1)))?.scrollIntoView();
  }, [hash]);
  return (
    <>
      <VersionPicker kit={kit} address={address} />
      {kit.version === 'draft' && (
        <p className="strip">
          초안입니다. 흐름은 발행한 버전만 쓰므로 여기 보이는 변경은 아직 어느 화면에도 없습니다.
        </p>
      )}
      <section aria-labelledby="tokens">
        <h2 id="tokens">토큰 {kit.tokens.length}개</h2>
        {kit.tokens.length === 0 ? (
          <p className="quiet">아직 토큰이 없습니다.</p>
        ) : (
          <TokenList tokens={kit.tokens} refused={prepared.refusedTokens} />
        )}
      </section>
      <section aria-labelledby="parts">
        <h2 id="parts">부품 {kit.parts.length}개</h2>
        {kit.parts.length === 0 && <p className="quiet">아직 부품이 없습니다.</p>}
        {kit.parts.length > 6 && (
          <nav aria-label="부품 바로 가기" className="part-links">
            {kit.parts.map((part) => (
              <a key={part.id} href={`#part-${part.id}`}>
                {part.name}
              </a>
            ))}
          </nav>
        )}
        <div className="parts">
          {kit.parts.map((part) => (
            <PartCard key={part.id} part={part} kit={prepared} />
          ))}
        </div>
      </section>
    </>
  );
}

function VersionPicker({ kit, address }: { readonly kit: Kit; readonly address: string }) {
  const navigate = useNavigate();
  return (
    <label className="picker">
      버전
      <select
        value={String(kit.version)}
        onChange={(event) => void navigate(`${address}?version=${event.target.value}`)}
      >
        <option value="draft">초안</option>
        {kit.releases.map((release) => (
          <option key={release.version} value={release.version}>
            버전 {release.version}
          </option>
        ))}
      </select>
    </label>
  );
}
