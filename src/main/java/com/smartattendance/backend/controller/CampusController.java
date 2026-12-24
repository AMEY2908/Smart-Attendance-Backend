package com.smartattendance.backend.controller;

import com.smartattendance.backend.security.AccessGuard;
import com.smartattendance.backend.config.RateLimiter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import java.util.Locale;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class CampusController {
    private final JdbcTemplate db;
    private final PasswordEncoder encoder;
    private final RateLimiter limiter;
    private final AccessGuard guard;

    public record Person(long id,String name,String email,String role) {}
    public record Subject(long id,String code,String name,long teacherId) {}
    public record Membership(long courseId,long studentId) {}
    public record Directory(List<Person> people,List<Subject> courses,List<Membership> roster) {}
    public record Account(@NotBlank @Size(max=80) String name,@NotBlank @Email @Size(max=200) String email,
                          @NotNull @Pattern(regexp="STUDENT|TEACHER") String role,
                          @NotBlank @Size(min=12,max=72) String password) {
        @Override public String toString(){return "Account[redacted]";}
    }
    public record Name(@NotBlank @Size(max=80) String name) {}
    public record CourseInput(@NotBlank @Size(max=100) String name,
        @NotNull @Pattern(regexp="[A-Za-z0-9_-]{2,24}") String code,@Positive long teacherId) {}

    @GetMapping
    @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Directory directory(){
        return new Directory(
            db.query("select id,name,email,role from users where role in ('TEACHER','STUDENT') order by name,id",
                (r,n)->new Person(r.getLong(1),r.getString(2),r.getString(3),r.getString(4))),
            db.query("select id,code,name,teacher_id from courses where not archived order by code",
                (r,n)->new Subject(r.getLong(1),r.getString(2),r.getString(3),r.getLong(4))),
            db.query("select course_id,student_id from enrollments",
                (r,n)->new Membership(r.getLong(1),r.getLong(2))));
    }

    private void log(String action,String detail){
        db.update("insert into campus_log(actor,event,detail) values(?,?,?)",guard.current().getId(),action,detail);
    }
    private void limit(){limiter.check("campus:"+guard.current().getId(),30);}
    private void changed(int count){
        if(count!=1) throw new ResponseStatusException(CONFLICT,"Already exists or selection changed");
    }

    @PostMapping("/people")
    @Transactional
    public void create(@Valid @RequestBody Account body){
        limit();
        if(body.password().getBytes(java.nio.charset.StandardCharsets.UTF_8).length>72)
            throw new ResponseStatusException(BAD_REQUEST,"Password exceeds 72 bytes");
        String email=body.email().toLowerCase(Locale.ROOT);
        changed(db.update("""
            insert into users(name,email,role,password)
            select ?,?,?,? where not exists(select 1 from users where lower(email)=?)
            on conflict do nothing
            """,body.name().strip(),email,body.role(),encoder.encode(body.password()),email));
        log("Account created",body.role()+" #"+db.queryForObject("select id from users where email=?",Long.class,email));
    }

    @PutMapping("/people/{id}")
    @Transactional
    public void rename(@PathVariable long id,@Valid @RequestBody Name body){
        limit();
        changed(db.update("update users set name=? where id=? and role in ('STUDENT','TEACHER')",body.name().strip(),id));
        log("Account renamed","User "+id);
    }

    @PostMapping("/people/{id}/signout")
    @Transactional
    public void signout(@PathVariable long id){
        limit();
        db.update("""
            update auth_sessions set revoked=true where user_id=?
            and exists(select 1 from users where id=? and role in ('STUDENT','TEACHER'))
            """,id,id);
        log("Admin sign-out requested","User "+id);
    }

    @PostMapping("/courses")
    @Transactional
    public void course(@Valid @RequestBody CourseInput body){
        limit();
        String code=body.code().toUpperCase(Locale.ROOT);
        changed(db.update("""
            insert into courses(name,code,teacher_id)
            select ?,?,id from users where id=? and role='TEACHER'
            and not exists(select 1 from courses where upper(code)=?) on conflict do nothing
            """,body.name().strip(),code,body.teacherId(),code));
        log("Course created",code+" • teacher "+body.teacherId());
    }

    private void checkRoster(long course,long student){
        limit();
        if(db.queryForList("select id from courses where id=? and not archived for update",Long.class,course).isEmpty()
            || db.queryForList("select id from users where id=? and role='STUDENT'",Long.class,student).isEmpty())
            throw new ResponseStatusException(NOT_FOUND,"Unknown student or course");
        if(!db.queryForList("select id from lecture_sessions where course_id=? and closed_at is null",Long.class,course).isEmpty())
            throw new ResponseStatusException(CONFLICT,"Close attendance before changing enrollment");
    }

    @PutMapping("/courses/{course}/students/{student}")
    @Transactional
    public void enroll(@PathVariable long course,@PathVariable long student){
        checkRoster(course,student);
        if(db.update("insert into enrollments(course_id,student_id) values(?,?) on conflict do nothing",course,student)>0)log("Enrollment","Student "+student+" • course "+course);
    }

    @DeleteMapping("/courses/{course}/students/{student}")
    @Transactional
    public void remove(@PathVariable long course,@PathVariable long student){
        checkRoster(course,student);
        if(db.update("delete from enrollments where course_id=? and student_id=?",course,student)>0)log("Enrollment removed","Student "+student+" • course "+course);
    }
}
