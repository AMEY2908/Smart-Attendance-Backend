alter table users add column portrait bytea, add column issued_name varchar(255),
 add column issued_photo bytea,add column valid_until date,add column weekly_digest boolean not null default false;
-- Cards require explicit administrator issuance.
update users set card_active=false where role='STUDENT';
alter table users alter column card_active set default false;
create table card_passes(user_id bigint primary key references users(id), session_id varchar(36) not null,
 digest varchar(64) not null unique, expires timestamp not null);
create index ix_campus_actor on campus_log(actor,happened desc);
