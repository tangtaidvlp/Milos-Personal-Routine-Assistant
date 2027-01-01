-- F047 forgot password: the one current reset per user (emailed code, then the key it gave).
create table password_reset (
    user_id           uuid         not null primary key,
    code_hash         varchar(100),
    expires_at        timestamp(6) with time zone not null,
    failed_attempts   integer      not null,
    sent_at           timestamp(6) with time zone not null,
    sent_count        integer      not null,
    window_started_at timestamp(6) with time zone not null,
    key_hash          varchar(100),
    key_expires_at    timestamp(6) with time zone,
    constraint fk_password_reset_user foreign key (user_id) references users (id)
);
