-- 작은 홈랩에서 동시 발송과 재시도 판정을 같은 순서로 직렬화한다.
create table mailbox_gate (id integer primary key);
insert into mailbox_gate values (1);

create table mailbox_post (
    seq bigserial primary key,
    id varchar(36) not null unique,
    channel varchar(64) not null,
    root varchar(36) not null,
    created bigint not null,
    maintenance bigint not null default 0,
    external_key text unique,
    due bigint,
    body text not null
);
create index mailbox_thread on mailbox_post(root, seq);
create index mailbox_channel on mailbox_post(channel, seq);
create index mailbox_maintenance on mailbox_post(maintenance);
create index mailbox_dispatch on mailbox_post(due) where due is not null;
create index mailbox_created on mailbox_post(created);

create table mailbox_replay (
    scope varchar(64) primary key,
    fingerprint varchar(64) not null,
    created bigint not null,
    post_id varchar(36),
    response text not null
);
create index mailbox_replay_expiry on mailbox_replay(created);
create index mailbox_replay_post on mailbox_replay(post_id);

create table mailbox_session (
    ref varchar(48) primary key,
    registration text not null
);

create table mailbox_recipient (
    agent varchar(64) not null,
    item varchar(36) not null,
    post_id varchar(36) not null references mailbox_post(id) on delete cascade,
    primary key (agent, item)
);
create index mailbox_recipient_post on mailbox_recipient(post_id);
