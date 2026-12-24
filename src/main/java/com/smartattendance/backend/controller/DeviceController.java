package com.smartattendance.backend.controller;

import com.smartattendance.backend.security.AccessGuard;
import org.springframework.security.core.Authentication;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import lombok.RequiredArgsConstructor;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/account")
@RequiredArgsConstructor
public class DeviceController {
    private final AccessGuard guard;
    private final JdbcTemplate db;
    public record Device(String id,String label,long seen,long expires,boolean current) {}
    public record Overview(long students,long teachers,long courses,long openLectures,
                           long pending,long activeSessions,long records) {}

    @GetMapping("/devices")
    public List<Device> devices(Authentication auth) {
        return db.query("""
            select id,device_label,last_seen,expires_at from auth_sessions
            where user_id=? and not revoked and expires_at>? order by last_seen desc
            """,(rs,n)->new Device(rs.getString(1),rs.getString(2),rs.getLong(3),rs.getLong(4),
                rs.getString(1).equals(auth.getDetails())),guard.current().getId(),System.currentTimeMillis());
    }

    @DeleteMapping("/devices/{id}")
    @org.springframework.transaction.annotation.Transactional
    public void remove(@PathVariable UUID id,Authentication auth) {
        long uid=guard.current().getId();
        if(db.update("update auth_sessions set revoked=true where user_id=? and id=? and id<>? and not revoked",
            uid,id.toString(),auth.getDetails())>0)db.update("insert into campus_log(actor,event,detail) values(?,'Session revoked','One device')",uid);
    }

    @DeleteMapping("/devices")
    @org.springframework.transaction.annotation.Transactional
    public void others(Authentication auth) {
        long uid=guard.current().getId();
        int n=db.update("update auth_sessions set revoked=true where user_id=? and id<>? and not revoked",uid,auth.getDetails());
        db.update("insert into campus_log(actor,event,detail) values(?,'Other sessions revoked',?)",uid,"Devices: "+n);
    }

    @GetMapping("/overview")
    @PreAuthorize("hasRole('ADMIN')")
    public Overview overview() {
        return db.queryForObject("""
            select (select count(*) from users where role='STUDENT'),
              (select count(*) from users where role='TEACHER'),
              (select count(*) from courses),
              (select count(*) from lecture_sessions where closed_at is null and closes_at>current_timestamp),
              (select count(*) from attendance_requests where state='PENDING'),
              (select count(*) from auth_sessions where not revoked and expires_at>?),
              (select count(*) from attendance_records)
            """,(rs,n)->new Overview(rs.getLong(1),rs.getLong(2),rs.getLong(3),rs.getLong(4),
                rs.getLong(5),rs.getLong(6),rs.getLong(7)),System.currentTimeMillis());
    }
}
