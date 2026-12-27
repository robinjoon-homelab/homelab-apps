CREATE TABLE spaces (
    id uuid PRIMARY KEY,
    name text NOT NULL,
    slug text NOT NULL UNIQUE,
    remotes text[] NOT NULL
);

-- 본문은 순서까지 그대로 돌려줘야 해서 jsonb로 바꾸지 않고 적은 그대로 둔다. format은 그 글을 읽는 방법의 번호다.
CREATE TABLE kits (
    space_id uuid PRIMARY KEY REFERENCES spaces (id),
    draft text NOT NULL,
    draft_format integer NOT NULL,
    revision integer NOT NULL,
    released integer NOT NULL,
    released_revision integer NOT NULL
);

CREATE TABLE kit_releases (
    space_id uuid NOT NULL REFERENCES kits (space_id),
    version integer NOT NULL,
    design text NOT NULL,
    design_format integer NOT NULL,
    summary text,
    author text NOT NULL,
    client text,
    created_at timestamptz NOT NULL,
    PRIMARY KEY (space_id, version)
);

-- stage는 목록에 보여 주려고 저장할 때 계산해 둔 값이다. 판정에는 쓰지 않는다.
CREATE TABLE flows (
    id uuid PRIMARY KEY,
    space_id uuid NOT NULL REFERENCES spaces (id),
    title text NOT NULL,
    path text NOT NULL,
    body text NOT NULL,
    body_format integer NOT NULL,
    version integer NOT NULL,
    kit_version integer,
    stage text NOT NULL,
    trashed_at timestamptz,
    FOREIGN KEY (space_id, kit_version) REFERENCES kit_releases (space_id, version)
);

CREATE UNIQUE INDEX flows_live_path ON flows (space_id, path) WHERE trashed_at IS NULL;

CREATE TABLE flow_versions (
    flow_id uuid NOT NULL REFERENCES flows (id),
    version integer NOT NULL,
    body text NOT NULL,
    body_format integer NOT NULL,
    kit_version integer,
    summary text,
    author text NOT NULL,
    client text,
    created_at timestamptz NOT NULL,
    PRIMARY KEY (flow_id, version)
);

-- result는 저장과 함께 채운다. 비어 있는 줄은 아직 끝나지 않은 트랜잭션에서만 보인다.
CREATE TABLE operations (
    requester text NOT NULL,
    op_id text NOT NULL,
    fingerprint text NOT NULL,
    result text,
    created_at timestamptz NOT NULL,
    PRIMARY KEY (requester, op_id)
);

CREATE INDEX operations_age ON operations (created_at);
