package com.smartattendance.backend.controller;

import com.smartattendance.backend.security.AccessGuard;
import com.smartattendance.backend.config.RateLimiter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.time.LocalDate;
import java.util.List;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/insights")
public class InsightsController {
    private final JdbcTemplate db;
    private final AccessGuard guard;
    private final RateLimiter limits;
    private static final String CLOCK="([01][0-9]|2[0-3]):[0-5][0-9]";
    public record Slot(@NotNull @Pattern(regexp="Monday|Tuesday|Wednesday|Thursday|Friday|Saturday|Sunday") String day,
        @NotNull @Pattern(regexp=CLOCK) String start,@NotNull @Pattern(regexp=CLOCK) String end,
        @NotBlank @Size(max=40) String room) {}
    public record Row(long id,String code,String name,String day,String start,String end,String room,
        long present,long late,long absent,long previousAttended,long previousTotal) {}

    @PutMapping("/{id}/slot")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public void schedule(@PathVariable long id,@Valid @RequestBody Slot slot){
        limits.check("schedule:"+guard.current().getId(),30);
        if(slot.start().compareTo(slot.end())>=0) throw new ResponseStatusException(BAD_REQUEST,"Invalid time range");
        db.execute("lock table courses in share row exclusive mode");
        var teachers=db.queryForList("select teacher_id from courses where id=?",Long.class,id);
        if(teachers.isEmpty()) throw new ResponseStatusException(NOT_FOUND,"Unknown course");
        if(!db.queryForList("""
            select id from courses where id<>? and lower(day_of_week)=lower(?)
            and start_time<? and end_time>? and (teacher_id=? or lower(trim(room_number))=lower(?))
            """,Long.class,id,slot.day(),slot.end(),slot.start(),teachers.getFirst(),slot.room().strip()).isEmpty())
            throw new ResponseStatusException(CONFLICT,"Teacher or room already booked");
        db.update("update courses set day_of_week=?,start_time=?,end_time=?,room_number=? where id=?",
            slot.day(),slot.start(),slot.end(),slot.room().strip(),id);
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','TEACHER','STUDENT')")
    public List<Row> insights(@RequestParam int days){
        if(days!=7 && days!=30 && days!=90) throw new ResponseStatusException(BAD_REQUEST,"Invalid period");
        var user=guard.current();
        var end=LocalDate.now().plusDays(1);
        var start=end.minusDays(days);
        return db.query("""
            with counts as (
                select a.course_id, a.status, coalesce(l.opened_at,a.marked_at)>=? as recent
                from attendance_records a left join lecture_sessions l on l.id=a.lecture_session_id
                where coalesce(l.opened_at,a.marked_at)>=? and coalesce(l.opened_at,a.marked_at)<?
                and (l.id is null or l.closed_at is not null)
                and (?<>'STUDENT' or a.student_id=?)
            )
            select c.id,c.code,c.name,coalesce(c.day_of_week,''),coalesce(c.start_time,''),
                coalesce(c.end_time,''),coalesce(c.room_number,''),
                count(*) filter(where recent and status='PRESENT'),
                count(*) filter(where recent and status='LATE'),
                count(*) filter(where recent and status='ABSENT'),
                count(*) filter(where not recent and status in ('PRESENT','LATE')),
                count(*) filter(where not recent)
            from courses c left join counts a on c.id=a.course_id
            where ?='ADMIN' or (?='TEACHER' and c.teacher_id=?)
                or (?='STUDENT' and exists(select 1 from enrollments e where e.student_id=? and e.course_id=c.id))
            group by c.id order by c.start_time,c.code
            """,(r,n)->new Row(r.getLong(1),r.getString(2),r.getString(3),r.getString(4),r.getString(5),
                r.getString(6),r.getString(7),r.getLong(8),r.getLong(9),r.getLong(10),r.getLong(11),r.getLong(12)),
            start.atStartOfDay(),start.minusDays(days).atStartOfDay(),end.atStartOfDay(),user.getRole().name(),
            user.getId(),user.getRole().name(),user.getRole().name(),user.getId(),user.getRole().name(),user.getId());
    }
}
