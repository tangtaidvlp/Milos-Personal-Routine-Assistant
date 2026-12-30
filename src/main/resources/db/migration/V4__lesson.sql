-- F029 self lessons: short free-text notes a user keeps for themselves.
create table lesson (
    id          uuid          not null primary key,
    lesson_text varchar(1000) not null,
    created_at  timestamp(6) with time zone not null,
    updated_at  timestamp(6) with time zone not null,
    user_id     uuid          not null,
    constraint fk_lesson_user foreign key (user_id) references users (id)
);
create index idx_lesson_user on lesson (user_id, created_at);
