-- Apply to a v1.5.0 database with V1–V6 already installed.
alter table courses add column academic_year varchar(9), add column term integer check(term between 1 and 16),
 add column cohort varchar(48), add column section varchar(24),
 add column archived boolean not null default false,
 add column minimum integer not null default 75 check(minimum between 1 and 99),
 add column late_credit boolean not null default true, add column excuse_medical boolean not null default false;
alter table users add column cohort varchar(48), add column section varchar(24),
 add column academic_year varchar(9), add column card_active boolean not null default true;
create table class_slots(
 id bigserial primary key, course_id bigint not null references courses(id), weekday integer check(weekday between 1 and 7),
 once_on date, starts time not null, ends time not null, room varchar(64) not null,
 check (starts<ends), check ((weekday is null)<>(once_on is null)));
create index ix_slots_course on class_slots(course_id);
insert into class_slots(course_id,weekday,starts,ends,room)
select id,array_position(array['monday','tuesday','wednesday','thursday','friday','saturday','sunday'], lower(trim(day_of_week))),
 start_time::time,end_time::time,coalesce(room_number,'TBD') from courses
where lower(trim(day_of_week)) in ('monday','tuesday','wednesday','thursday','friday','saturday','sunday')
 and start_time ~ '^([01][0-9]|2[0-3]):[0-5][0-9]$' and end_time ~ '^([01][0-9]|2[0-3]):[0-5][0-9]$' and start_time<end_time;
create table no_class(slot_id bigint references class_slots(id) on delete cascade, day date,primary key(slot_id,day));
create table holidays(day date primary key,title varchar(80) not null);
create table academic_dispatch(event_key text primary key, sent_at timestamp default localtimestamp);
create table password_codes(user_id bigint primary key references users(id),digest text not null,
 expires timestamp not null, attempts integer not null default 0);
create table campus_log(id bigserial primary key,actor bigint,event varchar(100) not null,detail text not null,
 happened timestamp not null default localtimestamp);
create index ix_log_time on campus_log(happened desc);
create view scored as
 select a.id,a.student_id,a.course_id,a.status,a.marked_at,a.lecture_session_id,
 coalesce(l.opened_at,a.marked_at) as held,
 (a.status='PRESENT' or (a.status='LATE' and c.late_credit)) as credit
 from attendance_records a join courses c on c.id=a.course_id
 left join lecture_sessions l on l.id=a.lecture_session_id
 where (l.id is null or l.closed_at is not null)
 and not (c.excuse_medical and a.status='ABSENT' and exists
 (select 1 from attendance_requests r where r.record_id=a.id and r.kind='MEDICAL' and r.state='APPROVED'));
create index ix_score_student_course on attendance_records(student_id,course_id);
create index ix_medical on attendance_requests(record_id) where kind='MEDICAL' and state='APPROVED';
create view student_rates as
 select e.student_id,e.course_id,c.minimum,count(s.id) as total,count(s.id) filter(where s.credit) as attended
 from enrollments e join courses c on c.id=e.course_id left join scored s on s.course_id=e.course_id and s.student_id=e.student_id
 where not c.archived group by e.student_id,e.course_id,c.minimum;
create view next_classes as
 select t.id,t.course_id,t.room,d.day,t.starts,t.ends,d.day+t.starts as begins,d.day+t.ends as finishes,
 c.teacher_id,c.code,c.name
 from class_slots t join courses c on c.id=t.course_id
 cross join (select current_date+i as day from generate_series(0,27) i) d
 where not c.archived and (t.once_on=d.day or t.weekday=extract(isodow from d.day))
 and not exists(select from holidays h where h.day=d.day)
 and not exists(select from no_class n where n.slot_id=t.id and n.day=d.day);
