package com.smartattendance.backend.service;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.context.ApplicationEventPublisher;

@Service @RequiredArgsConstructor
public class WeeklyJob {
    private final JdbcTemplate db;
    private final NotificationService notifications;
    private final ApplicationEventPublisher events;

    @Scheduled(cron="0 0 8 * * MON") @Transactional
    public void send(){
        var rows=db.queryForList("""
            select u.id,u.email,current_date as week,count(*) as total,count(*) filter(where s.credit) as attended
            from scored s join users u on u.id=s.student_id join courses c on c.id=s.course_id
            join enrollments e on e.student_id=u.id and e.course_id=c.id
            where u.weekly_digest and u.role='STUDENT' and not c.archived and s.held>=current_date-7 and s.held<current_date
            group by u.id
            """);
        for(var r:rows){
            long user=((Number)r.get("id")).longValue();
            if(db.update("insert into academic_dispatch(event_key) values(?) on conflict do nothing","week/"+r.get("week")+"/"+user)==0)continue;
            String message="Last week you earned credit for "+r.get("attended")+" of "+r.get("total")+" counted classes. Open Trends for the breakdown.";
            notifications.bulletin(user,"Weekly attendance",message);
            events.publishEvent(new AcademicMail.Letter((String)r.get("email"),"Your weekly attendance",message));
        }
    }
}
