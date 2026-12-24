package com.smartattendance.backend.controller;

import com.smartattendance.backend.security.AccessGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.time.YearMonth;
import java.util.*;

@RestController @RequiredArgsConstructor @RequestMapping("/api/trends")
public class TrendsController {
    private final JdbcTemplate db;
    private final AccessGuard guard;
    @GetMapping
    public Map<String,Object> trends(@RequestParam String month){
        YearMonth ym;
        try{ym=YearMonth.parse(month);}
        catch(Exception e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Use YYYY-MM");}
        if(ym.getYear()<2000 || ym.getYear()>2200)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Unsupported year");
        var user=guard.current();
        String filter=switch(user.getRole()){
            case ADMIN -> "true";
            case STUDENT -> "e.student_id="+user.getId();
            case TEACHER -> "c.teacher_id="+user.getId();
        };
        var end=ym.plusMonths(1).atDay(1);
        var daily=db.queryForList("""
            select s.held::date::text as day,c.code,count(*) as total,count(*) filter(where credit) as attended
            from scored s join courses c on s.course_id=c.id
            join enrollments e on e.student_id=s.student_id and e.course_id=s.course_id
            where s.held>=? and s.held<? and not c.archived and
            """+filter+" group by s.held::date,c.code order by 1,2",ym.minusMonths(2).atDay(1),end);
        var streaks=db.queryForList("""
            with ordered as (
              select s.course_id,s.student_id,s.status,
                count(*) filter(where status<>'ABSENT') over(partition by s.student_id,s.course_id order by s.held desc,s.id desc rows unbounded preceding) as breaks
              from scored s join courses c on c.id=s.course_id join enrollments e on e.student_id=s.student_id and e.course_id=s.course_id
              where s.held<? and not c.archived and
            """+filter+"""
            )
            select c.code,u.name,u.roll_number,count(*) as streak from ordered o
            join users u on u.id=o.student_id join courses c on c.id=o.course_id
            where o.breaks=0 and o.status='ABSENT' group by c.code,u.id having count(*)>=2 order by streak desc,c.code
            """,end);
        return Map.of("daily",daily,"streaks",streaks);
    }
}
