import type { Token, TokenKind } from '../../../../domain/kit/kit';

const kinds: Readonly<Record<TokenKind, string>> = {
  COLOR: '색',
  TEXT: '글자',
  SPACE: '간격',
  RADIUS: '모서리',
  SHADOW: '그림자',
};

export function TokenList({
  tokens,
  refused,
}: {
  readonly tokens: readonly Token[];
  readonly refused: readonly Token[];
}) {
  const named = Object.entries(kinds) as [TokenKind, string][];
  const others = tokens.filter((token) => !Object.hasOwn(kinds, token.kind));
  return (
    <>
      {named.map(([kind, name]) => (
        <TokenGroup
          key={kind}
          name={name}
          tokens={tokens.filter((token) => token.kind === kind)}
          refused={refused}
        />
      ))}
      <TokenGroup name="그 밖" tokens={others} refused={refused} />
    </>
  );
}

function TokenGroup({
  name,
  tokens,
  refused,
}: {
  readonly name: string;
  readonly tokens: readonly Token[];
  readonly refused: readonly Token[];
}) {
  if (tokens.length === 0) return null;
  return (
    <>
      <h3>{name}</h3>
      <ul className="tokens">
        {tokens.map((token) => (
          <li key={token.name}>
            {refused.includes(token) ? (
              <span className="swatch refused">쓸 수 없는 값</span>
            ) : (
              <Swatch token={token} />
            )}
            <div>
              <strong>{token.name}</strong>
              <code>{token.value}</code>
              <span className="quiet">{token.usage}</span>
            </div>
          </li>
        ))}
      </ul>
    </>
  );
}

/** 색은 밝은 모드와 어두운 모드를 나란히 보인다. 걸러낸 값은 여기까지 오지 않는다. */
function Swatch({ token: { kind, value } }: { readonly token: Token }) {
  switch (kind) {
    case 'COLOR':
      return (
        <span className="swatch pair">
          <span style={{ colorScheme: 'light', background: value }} title="밝은 모드" />
          <span style={{ colorScheme: 'dark', background: value }} title="어두운 모드" />
        </span>
      );
    case 'TEXT':
      return (
        <span className="swatch sample-text" style={{ font: value }}>
          가나 Aa
        </span>
      );
    case 'SPACE':
      return (
        <span className="swatch space">
          <span style={{ width: value }} />
        </span>
      );
    case 'RADIUS':
      return (
        <span className="swatch corner">
          <span style={{ borderRadius: value }} />
        </span>
      );
    case 'SHADOW':
      return (
        <span className="swatch corner">
          <span style={{ boxShadow: value }} />
        </span>
      );
    default:
      return <span className="swatch" />;
  }
}
