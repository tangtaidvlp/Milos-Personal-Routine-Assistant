-- F030 to-do list: to-dos, their checklist steps, and the timeline block a to-do is scheduled in.
create table todo (
    id               uuid         not null primary key,
    user_id          uuid         not null,
    title            varchar(255) not null,
    notes            varchar(1000),
    due_date         date,
    priority         varchar(10),
    duration_minutes integer,
    category_id      uuid references task_category (id) on delete set null,
    completed_at     timestamp(6) with time zone,
    created_at       timestamp(6) with time zone not null,
    constraint fk_todo_user foreign key (user_id) references users (id)
);
create index idx_todo_user on todo (user_id, completed_at);

create table todo_step (
    todo_id   uuid         not null references todo (id) on delete cascade,
    position  integer      not null,
    step_text varchar(255) not null,
    done      boolean      not null,
    primary key (todo_id, position)
);

alter table daily_task add column todo_id uuid references todo (id) on delete set null;
create unique index ux_daily_task_todo on daily_task (todo_id);
