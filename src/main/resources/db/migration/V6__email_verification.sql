-- F043 email verification: who has proved their address, and the one current code per user.
alter table users add column email_verified boolean not null default false;

create table email_verification (
    user_id           uuid         not null primary key,
    code_hash         varchar(100),
    expires_at        timestamp(6) with time zone not null,
    failed_attempts   integer      not null,
    sent_at           timestamp(6) with time zone not null,
    sent_count        integer      not null,
    window_started_at timestamp(6) with time zone not null,
    constraint fk_email_verification_user foreign key (user_id) references users (id)
);
