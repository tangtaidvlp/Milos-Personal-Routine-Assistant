-- F025 usage analytics. No backfill (dev phase).

-- null = untouched, true = done, false = marked not done
alter table daily_task alter column completed drop not null;

create table app_event (
    id          uuid         not null primary key,
    kind        varchar(24)  not null check (kind in ('APP_OPENED','BUDDY_MESSAGE','BUDDY_UNDONE','REFLECTION_WRITTEN','GOAL_EDITED','ROUTINE_EDITED')),
    occurred_at timestamp(6) with time zone not null,
    local_date  date         not null,
    local_time  time         not null,
    user_id     uuid         not null,
    constraint fk_app_event_user foreign key (user_id) references users (id)
);
create index ix_app_event_user_time on app_event (user_id, occurred_at);
create index ix_app_event_time on app_event (occurred_at);

-- PostgreSQL names the inline V1 check <table>_<column>_check.
alter table noticed_item drop constraint noticed_item_kind_check;
alter table noticed_item add constraint noticed_item_kind_check
    check (kind in ('REPEATED_DROP','NO_PLAN_DAYS','COMPLETION_CHANGE','ALWAYS_DONE','BUDDY_UNDONE'));
