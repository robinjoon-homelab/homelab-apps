-- 조회 커서가 전진하지 못해도 이미 받은 사건을 다시 게시하지 않는다.
create table mailbox_slack_receipt (
    external_key text primary key
);

insert into mailbox_slack_receipt (external_key)
select external_key from mailbox_post where external_key is not null;
