import type { Permissions, ConnectionScope, AgentAccount } from '../../../../../domain/connection/connection';
import {
  CONNECTION_SCOPES,
  SCOPE_LABEL,
  grantedSpaceNames,
} from '../../../../../domain/connection/connection';
import type { Space } from '../../../../../domain/space/space';
import { pickableSpaces } from '../../../../../domain/space/space';
import { useSession } from '../../app/SessionContext';
import { GlobalLibraryGrant } from '../../common/GlobalLibraryGrant';

export function GrantFields({
  spaces,
  value,
  onChange,
}: {
  spaces: readonly Space[];
  value: Permissions;
  onChange: (next: Permissions) => void;
}) {
  const { me } = useSession();
  const shown = pickableSpaces(spaces, Object.keys(value.spaces));
  const change = (id: string, scope: string) => {
    const next = Object.fromEntries(Object.entries(value.spaces).filter(([key]) => key !== id));
    if (scope !== '') next[id] = scope as ConnectionScope;
    onChange({ ...value, spaces: next });
  };
  return (
    <fieldset className="field plain-fieldset">
      <legend>에이전트 계정 권한</legend>
      {shown.length === 0 ? <p>허용할 스페이스가 없습니다.</p> : null}
      {shown.map((space) => (
        <label key={space.id} className="list-row">
          <span className="row-main">
            {space.name} /{space.slug}
          </span>
          <select
            value={value.spaces[space.id] ?? ''}
            onChange={(event) => change(space.id, event.target.value)}
          >
            <option value="">허용 안 함</option>
            {CONNECTION_SCOPES.filter(
              (s) =>
                me.owner ||
                s === 'read' ||
                space.permission === 'edit' ||
                (space.permission === 'comment' && s === 'comment'),
            ).map((s) => (
              <option value={s} key={s}>
                {SCOPE_LABEL[s]}
              </option>
            ))}
          </select>
        </label>
      ))}
      {me.owner ? (
        <GlobalLibraryGrant
          checked={value.manageGlobalLibrary}
          onChange={(checked) => onChange({ ...value, manageGlobalLibrary: checked })}
        />
      ) : null}
    </fieldset>
  );
}

export function GrantSummary({ account, spaces }: { account: AgentAccount; spaces: readonly Space[] }) {
  const names = grantedSpaceNames(account, spaces);
  return (
    <div className="small">
      {names.length === 0
        ? '허용한 스페이스 없음'
        : Object.values(account.spaces)
            .map((s, i) => (names[i] ?? '') + ' · ' + SCOPE_LABEL[s])
            .join(', ')}
      {account.manageGlobalLibrary ? ' · 전역 라이브러리 관리' : ''}
    </div>
  );
}
