-- Baseline schema (production phase 1). Generated from the JPA entities with the
-- PostgreSQL dialect; replaces the old db/*.sql scripts. Never edit an applied
-- migration: add V2__..., V3__... instead.

create table users (
    id                 uuid         not null primary key,
    email              varchar(255) not null,
    password_hash      varchar(255),
    username           varchar(255),
    time_zone          varchar(64),
    onboard_completed  boolean      not null,
    created_at         timestamp(6) with time zone,
    noticed_checked_on date,
    constraint ux_users_email unique (email)
);

create table refresh_tokens (
    id          uuid         not null primary key,
    token_val   varchar(512) not null unique,
    expiry_date timestamp(6) with time zone not null,
    is_revoked  boolean      not null,
    user_id     uuid         not null,
    constraint fk_refresh_tokens_user foreign key (user_id) references users (id)
);

create table user_setting (
    user_id       uuid         not null,
    setting_key   varchar(64)  not null,
    setting_value varchar(255) not null,
    updated_at    timestamp(6) with time zone not null,
    primary key (user_id, setting_key),
    constraint fk_user_setting_user foreign key (user_id) references users (id)
);

create table default_routine (
    id           uuid         not null primary key,
    name         varchar(255),
    routine_type varchar(255) not null check (routine_type in ('DAILY','WEEKEND')),
    color_cursor integer      not null default 0,
    user_id      uuid         not null,
    constraint ux_default_routine_user_type unique (user_id, routine_type),
    constraint fk_default_routine_user foreign key (user_id) references users (id)
);

create table routine_task_template (
    id                 uuid         not null primary key,
    name               varchar(255),
    description        varchar(255),
    color              varchar(255),
    start_time         time(0),
    duration_minutes   integer      not null,
    overlay            boolean      not null default false,
    default_routine_id uuid         not null,
    constraint fk_routine_task_template_routine foreign key (default_routine_id) references default_routine (id)
);

create table daily_routine (
    id           uuid    not null primary key,
    date         date    not null,
    color_cursor integer not null default 0,
    user_id      uuid    not null,
    constraint ux_daily_routine_user_date unique (user_id, date),
    constraint fk_daily_routine_user foreign key (user_id) references users (id)
);

create table daily_task (
    id               uuid         not null primary key,
    name             varchar(255),
    description      varchar(255),
    color            varchar(32),
    start_time       time(0),
    duration_minutes integer      not null,
    overlay          boolean      not null default false,
    completed        boolean      not null,
    daily_routine_id uuid         not null,
    routine_item_id  uuid, -- template the task was copied from; no FK on purpose
    constraint fk_daily_task_routine foreign key (daily_routine_id) references daily_routine (id)
);
create index ix_daily_task_routine on daily_task (daily_routine_id);

create table daily_reflection (
    id                 uuid    not null primary key,
    reflection_date    date    not null,
    color_cursor       integer not null default 0,
    created_at         timestamp(6) with time zone not null,
    content_updated_at timestamp(6) with time zone not null,
    feedback_text      text,
    feedback_at        timestamp(6) with time zone,
    user_id            uuid    not null,
    constraint ux_daily_reflection_user_date unique (user_id, reflection_date),
    constraint fk_daily_reflection_user foreign key (user_id) references users (id)
);

create table reflection_task (
    id                  uuid         not null primary key,
    name                varchar(255) not null,
    description         varchar(255),
    color               varchar(32),
    start_time          time(0)      not null,
    duration_minutes    integer      not null,
    daily_reflection_id uuid         not null,
    planned_task_id     uuid, -- daily_task it was copied from; no FK on purpose
    constraint fk_reflection_task_reflection foreign key (daily_reflection_id) references daily_reflection (id)
);

create table chat_conversation (
    id                     uuid   not null primary key,
    user_id                uuid   not null,
    last_message_seq       bigint not null,
    summarized_through_seq bigint not null,
    summary_text           text,
    summary_updated_at     timestamp(6) with time zone,
    created_at             timestamp(6) with time zone not null,
    updated_at             timestamp(6) with time zone not null,
    constraint ux_chat_conversation_user unique (user_id),
    constraint fk_chat_conversation_user foreign key (user_id) references users (id)
);

create table chat_message (
    id              uuid        not null primary key,
    conversation_id uuid        not null,
    seq             bigint      not null,
    role            varchar(16) not null check (role in ('USER','ASSISTANT')),
    content         text        not null,
    page            varchar(64),
    created_at      timestamp(6) with time zone not null,
    constraint ux_chat_message_seq unique (conversation_id, seq),
    constraint fk_chat_message_conversation foreign key (conversation_id) references chat_conversation (id)
);

create table buddy_check_in (
    id         uuid       not null primary key,
    check_date date       not null,
    status     varchar(8) not null check (status in ('PENDING','POSTED','FAILED','SKIPPED')),
    attempts   integer    not null,
    claimed_at timestamp(6) with time zone not null,
    user_id    uuid       not null,
    constraint ux_buddy_check_in_user_day unique (user_id, check_date),
    constraint fk_buddy_check_in_user foreign key (user_id) references users (id)
);

create table noticed_item (
    id           uuid         not null primary key,
    kind         varchar(24)  not null check (kind in ('REPEATED_DROP','NO_PLAN_DAYS','COMPLETION_CHANGE','ALWAYS_DONE')),
    subject_key  varchar(64)  not null,
    subject_name varchar(255),
    text         varchar(300) not null,
    status       varchar(8)   not null check (status in ('ACTIVE','CLEARED')),
    noticed_on   date         not null,
    cleared_on   date,
    user_id      uuid         not null,
    constraint ux_noticed_item_user_kind_subject unique (user_id, kind, subject_key),
    constraint fk_noticed_item_user foreign key (user_id) references users (id)
);

create table personal_goal (
    id          uuid         not null primary key,
    goal_text   varchar(150) not null,
    how_to_help varchar(500),
    created_at  timestamp(6) with time zone not null,
    updated_at  timestamp(6) with time zone not null,
    user_id     uuid         not null,
    constraint fk_personal_goal_user foreign key (user_id) references users (id)
);
create index idx_personal_goal_user on personal_goal (user_id, created_at);

create table activity_record (
    id          uuid        not null primary key,
    actor       varchar(8)  not null check (actor in ('USER','BUDDY')),
    kind        varchar(16) not null check (kind in ('ADDED','CHANGED','DONE','NOT_DONE','REMOVED','DAY_RESET')),
    plan_date   date        not null,
    occurred_at timestamp(6) with time zone not null,
    task_id     uuid, -- history outlives tasks; no FK on purpose
    task_name   varchar(255),
    detail      varchar(255),
    user_id     uuid        not null,
    constraint fk_activity_record_user foreign key (user_id) references users (id)
);
create index ix_activity_record_user_time on activity_record (user_id, occurred_at);
create index ix_activity_record_time on activity_record (occurred_at);
