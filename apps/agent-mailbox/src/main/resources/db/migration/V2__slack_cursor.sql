create table slack_cursor (
    scope text not null,
    thread_ts text not null,
    checked_ts text not null,
    primary key (scope, thread_ts)
);

create table slack_dispatch (
    post_id varchar(36) primary key references mailbox_post(id) on delete cascade,
    dispatch_id uuid not null unique
);
