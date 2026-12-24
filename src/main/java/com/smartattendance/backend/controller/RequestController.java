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
import org.springframework.http.HttpStatus;
import java.util.List;

@RestController
@RequestMapping("/api/desk")
@RequiredArgsConstructor
public class RequestController {
    private final AccessGuard guard;
    private final com.smartattendance.backend.service.NotificationService notifications;
    private final JdbcTemplate db;
    private final RateLimiter limits;

    public record Day(long id,String course,String day,String time,String status,boolean closed,boolean medical) {}
    public record Ticket(long id,long recordId,String student,String course,String day,String kind,
                         String original,String target,String reason,String state,String reply) {}
    public record Submit(@Positive long recordId,@NotNull @Pattern(regexp="CORRECTION|MEDICAL") String kind,
                         @NotNull @Pattern(regexp="PRESENT|LATE|ABSENT") String target,
                         @NotBlank @Size(max=400) String reason) {}
    public record Decision(@NotNull Boolean approve,@NotBlank @Size(max=400) String reply) {}

    @GetMapping("/days")
    @PreAuthorize("hasRole('STUDENT')")
    public List<Day> days() {
        return db.query("""
            select a.id,c.name,coalesce(l.opened_at,a.marked_at) as moment,a.status,
              (l.id is null or l.closed_at is not null),
              exists(select 1 from attendance_requests r where r.record_id=a.id and r.kind='MEDICAL' and r.state='APPROVED')
            from attendance_records a join courses c on c.id=a.course_id
            left join lecture_sessions l on l.id=a.lecture_session_id
            where a.student_id=? order by moment desc,a.id desc
            """,(rs,n)->{
                var t=rs.getTimestamp(3).toLocalDateTime();
                return new Day(rs.getLong(1),rs.getString(2),t.toLocalDate().toString(),
                    t.toLocalTime().toString().substring(0,5),rs.getString(4),rs.getBoolean(5),rs.getBoolean(6));
            },guard.current().getId());
    }

    @GetMapping("/requests")
    @PreAuthorize("hasAnyRole('STUDENT','TEACHER')")
    public List<Ticket> requests() {
        var user=guard.current();
        String scope=user.getRole().name().equals("TEACHER") ? "c.teacher_id=?" : "r.student_id=?";
        return db.query("""
            select r.id,a.id,u.name,c.name,coalesce(l.opened_at,a.marked_at),r.kind,
                r.original_status,r.requested_status,r.reason,r.state,coalesce(r.reply,'')
            from attendance_requests r join attendance_records a on a.id=r.record_id and a.student_id=r.student_id
            join users u on u.id=r.student_id join courses c on c.id=a.course_id
            left join lecture_sessions l on l.id=a.lecture_session_id
            where
            """+scope+" order by (r.state='PENDING') desc,r.id desc",
            (rs,n)->new Ticket(rs.getLong(1),rs.getLong(2),rs.getString(3),rs.getString(4),
                rs.getTimestamp(5).toLocalDateTime().toLocalDate().toString(),rs.getString(6),
                rs.getString(7),rs.getString(8),rs.getString(9),rs.getString(10),rs.getString(11)),user.getId());
    }

    @PostMapping("/requests")
    @PreAuthorize("hasRole('STUDENT')")
    @Transactional
    public void submit(@Valid @RequestBody Submit body) {
        long uid=guard.current().getId();
        limits.check("desk:"+uid,12);
        var rows=db.queryForList("""
            select a.status from attendance_records a join courses live on live.id=a.course_id and not live.archived left join lecture_sessions l on l.id=a.lecture_session_id
            where a.id=? and a.student_id=? and (l.id is null or l.closed_at is not null)
            and exists(select 1 from enrollments e where e.course_id=a.course_id and e.student_id=a.student_id)
            for update of a,live
            """,String.class,body.recordId(),uid);
        if(rows.isEmpty()) throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Unavailable record");
        String old=rows.getFirst();
        boolean leave=body.kind().equals("MEDICAL");
        if(leave ? !old.equals("ABSENT") || !body.target().equals(old) : old.equals(body.target()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Choose a valid status");
        int changed=db.update("""
            insert into attendance_requests(record_id,student_id,kind,original_status,requested_status,reason)
            select ?,?,?,?,?,? where not exists(select 1 from attendance_requests where record_id=?
                and (state='PENDING' or (kind='MEDICAL' and state='APPROVED' and ?)))
            on conflict do nothing
            """,body.recordId(),uid,body.kind(),old,body.target(),body.reason().strip(),body.recordId(),leave);
        if(changed!=1) throw conflict();
        db.queryForList("select c.teacher_id from courses c join attendance_records a on a.course_id=c.id where a.id=? and c.teacher_id is not null",
            Long.class,body.recordId()).forEach(teacher -> notifications.requestUpdate(teacher,true));
    }

    @PostMapping("/requests/{id}")
    @PreAuthorize("hasRole('TEACHER')")
    @Transactional
    public void decide(@PathVariable long id,@Valid @RequestBody Decision decision) {
        long uid=guard.current().getId();
        var rows=db.queryForList("""
            select r.* from attendance_requests r join attendance_records a on r.record_id=a.id and r.student_id=a.student_id
            join courses c on c.id=a.course_id where r.id=? and c.teacher_id=? for update of r,a,c
            """,id,uid);
        if(rows.isEmpty()) throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Access denied");
        var row=rows.getFirst();
        if(!"PENDING".equals(row.get("state"))) throw conflict();
        if(decision.approve() && db.update("""
            update attendance_records set status=? where id=? and status=? and student_id=?
            """,row.get("requested_status"),row.get("record_id"),row.get("original_status"),row.get("student_id"))!=1)
            throw conflict();
        db.update("update attendance_requests set state=?,reply=?,reviewer_id=?,reviewed_at=current_timestamp where id=?",
            decision.approve()?"APPROVED":"REJECTED",decision.reply().strip(),uid,id);
        db.update("insert into campus_log(actor,event,detail) values(?,?,?)",uid,
            row.get("kind")+(decision.approve()?" approved":" rejected"),
            "Record "+row.get("record_id")+" • "+row.get("original_status")+" → "+row.get(decision.approve()?"requested_status":"original_status"));
        notifications.requestUpdate(((Number)row.get("student_id")).longValue(),false);
    }

    private ResponseStatusException conflict() {
        return new ResponseStatusException(HttpStatus.CONFLICT,"Record changed or already submitted");
    }
}
