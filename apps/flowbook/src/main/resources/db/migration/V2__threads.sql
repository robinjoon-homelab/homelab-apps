-- changed_at은 목록의 순서를 정한다. answers는 이 스레드에 답해 저장한 흐름의 버전이다.
CREATE TABLE threads (
    id uuid PRIMARY KEY,
    flow_id uuid NOT NULL REFERENCES flows (id),
    version integer NOT NULL,
    node_id text,
    element_id text,
    by_agent boolean NOT NULL,
    status text NOT NULL,
    answers integer[] NOT NULL,
    created_at timestamptz NOT NULL,
    changed_at timestamptz NOT NULL
);

CREATE INDEX threads_flow ON threads (flow_id, status);
CREATE INDEX threads_latest ON threads (status, changed_at DESC);

-- author_key는 자기 댓글인지 볼 때만 쓴다.
CREATE TABLE comments (
    id uuid PRIMARY KEY,
    thread_id uuid NOT NULL REFERENCES threads (id) ON DELETE CASCADE,
    position integer NOT NULL,
    author_key text NOT NULL,
    author text NOT NULL,
    client text,
    body text NOT NULL,
    created_at timestamptz NOT NULL,
    edited_at timestamptz
);

CREATE INDEX comments_thread ON comments (thread_id, position);

-- 스레드가 바뀔 때마다 늘어난다. 웹이 본문을 읽지 않고 바뀌었는지 확인한다.
ALTER TABLE flows ADD COLUMN discussion integer NOT NULL DEFAULT 0;
