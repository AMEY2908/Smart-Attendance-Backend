package com.smartattendance.backend.controller;

import com.smartattendance.backend.security.AccessGuard;
import com.smartattendance.backend.config.RateLimiter;
import com.smartattendance.backend.model.Role;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.time.*;
import java.util.*;
import static org.springframework.http.HttpStatus.*;

@RestController @RequiredArgsConstructor @RequestMapping("/api/academic")
@Transactional
public class AcademicController {
    private final JdbcTemplate db;
    private final AccessGuard guard;
    private final PasswordEncoder encoder;
    private final RateLimiter limits;
    private static final String ADMIN="hasRole('ADMIN')";
    private static void check(boolean ok){
        if(!ok) throw new ResponseStatusException(CONFLICT,"Check the date, roster, open lectures and timetable conflicts");
    }
    private void note(String event,String detail){
        db.update("insert into campus_log(actor,event,detail) values(?,?,?)",guard.current().getId(),event,detail);
    }
    private void lock(long course){
        limits.check("academic:"+guard.current().getId(),40);
        check(!db.queryForList("select id from courses where id=? and not archived for update",course).isEmpty());
        check(db.queryForList("select id from lecture_sessions where course_id=? and closed_at is null",course).isEmpty());
    }
    private String scope(){
        var u=guard.current();
        return switch(u.getRole()){
            case ADMIN -> "true";
            case TEACHER -> "c.teacher_id="+u.getId();
            case STUDENT -> "exists(select 1 from enrollments e where e.course_id=c.id and e.student_id="+u.getId()+")";
        };
    }
    @GetMapping
    public Map<String,Object> overview(){
        String allowed=scope();
        Map<String,Object> data=new HashMap<>();
        data.put("courses",db.queryForList("""
            select c.id,c.name,c.code,c.archived,c.minimum,c.late_credit,c.excuse_medical,
             c.academic_year,c.term,c.cohort,c.section,c.department from courses c where
            """+allowed+" order by c.archived,c.code"));
        data.put("agenda",db.queryForList("""
            select n.id,n.course_id,c.code,n.day::text as day,n.starts::text as starts,n.ends::text as ends,n.room,
            case when localtimestamp>=n.finishes then 'Finished' when localtimestamp>=n.begins then 'Live' else 'Upcoming' end as state
            from next_classes n join courses c on c.id=n.course_id where
            """+allowed+" order by n.begins,c.code"));
        data.put("holidays",db.queryForList("select day::text as day,title from holidays where day>=current_date order by day"));
        if(guard.current().getRole()==Role.ADMIN){
            data.put("slots",db.queryForList("""
                select t.id,t.course_id,c.code,t.weekday,t.once_on::text as day,t.starts::text as starts,t.ends::text as ends,t.room
                from class_slots t join courses c on c.id=t.course_id where not c.archived and (t.once_on is null or t.once_on>=current_date)
                order by c.code,t.weekday,t.starts
                """));
            data.put("students",db.queryForList("""
                select id,name,roll_number,department,semester as term,cohort,section,academic_year,card_active
                from users where role='STUDENT' order by name,id
                """));
        }
        data.put("shortage",db.queryForList("""
            select c.code,u.name,u.roll_number,r.total,r.attended,r.minimum,
            ceiling((r.minimum*r.total-100*r.attended)::numeric/(100-r.minimum)) as needed
            from student_rates r join users u on u.id=r.student_id join courses c on c.id=r.course_id
            where r.attended*100<r.minimum*r.total and
            """+(guard.current().getRole()==Role.STUDENT?"u.id="+guard.current().getId():allowed)+" order by c.code,u.name"));
        return data;
    }

    public record Group(@NotNull @Pattern(regexp="[0-9]{4}-[0-9]{4}") String year,
        @Min(1) @Max(16) int term,@NotBlank @Size(max=48) String cohort,
        @NotBlank @Size(max=24) String section,@NotBlank @Size(max=80) String department){
        void validate(){check(Integer.parseInt(year.substring(5))==Integer.parseInt(year.substring(0,4))+1);}
    }
    public record Policy(@Valid @NotNull Group group,@Min(1) @Max(99) int minimum,boolean late,boolean medical){}
    @PostMapping("/course/{id}") @PreAuthorize(ADMIN)
    public void course(@PathVariable long id,@Valid @RequestBody Policy body){
        lock(id);
        Group g=body.group();g.validate();
        db.update("""
            update courses set academic_year=?,term=?,cohort=?,section=?,department=?,minimum=?,late_credit=?,excuse_medical=? where id=?
            """,g.year(),g.term(),g.cohort(),g.section(),g.department(),body.minimum(),body.late(),body.medical(),id);
        note("Course policy",id+" • "+body);
    }
    @PostMapping("/archive/{id}") @PreAuthorize(ADMIN)
    public void archive(@PathVariable long id){
        lock(id);
        check(db.queryForList("""
            select 1 from attendance_requests r join attendance_records a on r.record_id=a.id
            where a.course_id=? and r.state='PENDING'
            """,id).isEmpty());
        db.update("update courses set archived=true where id=?",id);
        note("Course archived","Course "+id);
    }
    public record Promotion(@NotEmpty @Size(max=500) List<@NotNull @Positive Long> ids,@Valid @NotNull Group group){}
    @PostMapping("/promote") @PreAuthorize(ADMIN)
    public void promote(@Valid @RequestBody Promotion promotion){
        Group g=promotion.group();g.validate();
        for(long id:new TreeSet<>(promotion.ids())){
            check(1==db.update("""
                update users set card_active=false,academic_year=?,semester=?,cohort=?,section=?,department=? where id=? and role='STUDENT'
                """,g.year(),g.term(),g.cohort(),g.section(),g.department(),id));
            note("Student placement",id+" • "+g);
        }
    }

    public record Holiday(@NotNull LocalDate day,@NotNull @Size(max=80) String title){}
    @PostMapping("/holiday") @PreAuthorize(ADMIN)
    public void holiday(@Valid @RequestBody Holiday h){
        check(!h.day().isBefore(LocalDate.now()));
        db.execute("lock table class_slots in share row exclusive mode");
        if(h.title().isBlank())db.update("delete from holidays where day=?",h.day());
        else db.update("insert into holidays values(?,?) on conflict(day) do update set title=excluded.title",h.day(),h.title().strip());
        note("Holiday",h.toString());
    }
    public record Meeting(@Positive long course,@Min(0) @Max(7) int weekday,LocalDate day,
        @NotNull LocalTime start,@NotNull LocalTime end,@NotBlank @Size(max=60) String room,
        Long replace,LocalDate original){}
    private void cancel(long id,long course,LocalDate date){
        check(!date.isBefore(LocalDate.now()));
        check(1==db.update("""
            insert into no_class(slot_id,day) select id,cast(? as date) from class_slots where id=? and course_id=?
            and (once_on=? or weekday=?) on conflict do nothing
            """,date,id,course,date,date.getDayOfWeek().getValue()));
    }
    @PostMapping("/slot") @PreAuthorize(ADMIN)
    public void add(@Valid @RequestBody Meeting m){
        lock(m.course());
        db.execute("lock table class_slots in share row exclusive mode");
        check(m.start().isBefore(m.end()) && ((m.day()==null)==(m.weekday()>0)));
        if(m.day()!=null)check(!m.day().isBefore(LocalDate.now()) && db.queryForList("select day from holidays where day=?",m.day()).isEmpty());
        if(m.replace()!=null){
            check(m.day()!=null && m.original()!=null);
            cancel(m.replace(),m.course(),m.original());
        }
        int weekday=m.day()==null?m.weekday():m.day().getDayOfWeek().getValue();
        check(db.queryForList("""
            select t.id from class_slots t join courses c on c.id=t.course_id where not c.archived
            and (c.teacher_id=(select teacher_id from courses where id=?) or lower(trim(t.room))=lower(?))
            and t.starts<? and t.ends>? and
            ((cast(? as date) is null and (t.weekday=? or (t.once_on>=current_date and extract(isodow from t.once_on)=?
             and not exists(select from no_class n where n.slot_id=t.id and n.day=t.once_on))))
            or (cast(? as date) is not null and (t.weekday=? or t.once_on=?) and
             not exists(select from no_class n where n.slot_id=t.id and n.day=?)))
            """,m.course(),m.room().strip(),m.end(),m.start(),m.day(),weekday,weekday,m.day(),weekday,m.day(),m.day()).isEmpty());
        db.update("insert into class_slots(course_id,weekday,once_on,starts,ends,room) values(?,?,?,?,?,?)",
            m.course(),m.day()==null?weekday:null,m.day(),m.start(),m.end(),m.room().strip());
        sync(m.course());
        note("Schedule updated",m.toString());
    }
    private void sync(long course){
        db.update("""
            update courses set (day_of_week,start_time,end_time,room_number)=
             (select (array['Monday','Tuesday','Wednesday','Thursday','Friday','Saturday','Sunday'])[weekday],
              to_char(starts,'HH24:MI'),to_char(ends,'HH24:MI'),room from class_slots where course_id=? and weekday is not null
              order by weekday,starts limit 1) where id=?
            """,course,course);
    }
    @DeleteMapping("/slot/{id}") @PreAuthorize(ADMIN)
    public void remove(@PathVariable long id,@RequestParam long course,@RequestParam(required=false) LocalDate day){
        lock(course);
        db.execute("lock table class_slots in share row exclusive mode");
        if(day==null)check(1==db.update("delete from class_slots where id=? and course_id=?",id,course));
        else cancel(id,course,day);
        sync(course);
        note("Schedule removed",course+" • slot "+id+" • "+(day==null?"series":day));
    }

    public record Intake(@NotBlank @Size(max=80) String name,@NotBlank @Email @Size(max=200) String email,
                         @NotNull @Pattern(regexp="[A-Za-z0-9_-]{1,40}") String roll){}
    public record ImportBatch(@Positive long course,@NotEmpty @Size(max=100) List<@NotNull @Valid Intake> rows,boolean apply){}
    @PostMapping("/import") @PreAuthorize(ADMIN)
    public List<String> roster(@Valid @RequestBody ImportBatch body){
        lock(body.course());
        if(body.apply()) db.execute("lock table users in share row exclusive mode");
        var emails=new HashSet<String>();
        var rolls=new HashSet<String>();
        List<String> result=new ArrayList<>();
        for(var row:body.rows()){
            String email=row.email().toLowerCase(Locale.ROOT), roll=row.roll().toUpperCase(Locale.ROOT);
            String outcome;
            var people=db.queryForList("""
                select id,role,lower(email)=? and upper(roll_number)=? as matches
                from users where lower(email)=? or upper(roll_number)=?
                """,email,roll,email,roll);
            if(!emails.add(email) | !rolls.add(roll)) outcome="Duplicate in file";
            else if(!people.isEmpty() && (people.size()!=1 || !"STUDENT".equals(people.getFirst().get("role"))
                     || !Boolean.TRUE.equals(people.getFirst().get("matches")))) outcome="Email or roll conflict";
            else {
                boolean create=people.isEmpty();
                Long student=create?null:((Number)people.getFirst().get("id")).longValue();
                if(create && body.apply()){
                    student=db.queryForObject("""
                        insert into users(name,email,password,role,roll_number,department,semester,academic_year,cohort,section)
                        select ?,?,?,'STUDENT',?,department,term,academic_year,cohort,section from courses where id=? returning id
                        """,Long.class,row.name().strip(),email,encoder.encode(UUID.randomUUID().toString()),roll,body.course());
                    note("Student created","Student "+student);
                }
                if(!create && !db.queryForList("select 1 from enrollments where student_id=? and course_id=?",student,body.course()).isEmpty())
                    outcome="Already enrolled";
                else if(body.apply()){
                    db.update("insert into enrollments(student_id,course_id) values(?,?)",student,body.course());
                    note("Enrollment","Student "+student+" • course "+body.course());
                    outcome=create?"Created and enrolled":"Enrolled";
                }else outcome=create?"Create and enroll":"Enroll existing student";
            }
            result.add(roll+" • "+row.name()+" • "+outcome);
        }
        return result;
    }
}
