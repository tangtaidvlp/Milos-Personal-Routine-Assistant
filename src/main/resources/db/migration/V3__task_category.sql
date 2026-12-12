-- F026 task categories. Tasks start uncategorised; existing users get the 5 defaults.
create table task_category (
    id       uuid         not null primary key,
    user_id  uuid         not null references users (id),
    name     varchar(40)  not null,
    color    varchar(32)  not null,
    includes varchar(300),
    purpose  varchar(300)
);
create unique index ux_task_category_user_name on task_category (user_id, lower(name));

alter table routine_task_template add column category_id uuid references task_category (id) on delete set null;
alter table daily_task            add column category_id uuid references task_category (id) on delete set null;

-- Existing users get the same 5 defaults new users get at sign-up (TaskCategoryService.DEFAULTS).
insert into task_category (id, user_id, name, color, includes, purpose)
select gen_random_uuid(), u.id, d.name, d.color, d.includes, d.purpose
from users u
cross join (values
    ('Work & Study', 'blue', 'Job tasks, meetings, coding, studying, side projects, skill building',
     'High-focus cognitive output and career/academic progress'),
    ('Health & Fitness', 'green', 'Workouts, stretching, sports, walking, hygiene, medical/self-care routines',
     'Physical maintenance and energy generation'),
    ('Meals & Nutrition', 'orange', 'Breakfast, lunch, dinner, snacks, coffee/tea, meal prep',
     'Daily biological anchors that structure morning, midday and evening blocks'),
    ('Life Caring', 'slate', 'Chores, groceries, bills, commuting, personal admin',
     'Necessary daily logistics that keep life running smoothly'),
    ('Rest & Leisure', 'purple', 'Sleep, naps, short breaks, gaming, movies, hobbies, time with friends or family',
     'Mental recovery, downtime and social recharging')
) as d (name, color, includes, purpose);
