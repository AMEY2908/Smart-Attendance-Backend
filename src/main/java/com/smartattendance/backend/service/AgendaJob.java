package com.smartattendance.backend.service;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name="app.agenda.enabled",matchIfMissing=true)
@Service @RequiredArgsConstructor
public class AgendaJob {
    private final JdbcTemplate db;
    private final NotificationService notices;

    @Scheduled(initialDelay=30000,fixedDelay=60000) @Transactional
    public void remind(){
        db.update("delete from academic_dispatch where sent_at<localtimestamp-interval '60 days'");
        db.update("delete from password_codes where expires<localtimestamp");
        var rows=db.queryForList("""
            select n.id,n.begins,n.code,n.room,n.teacher_id,n.course_id,to_char(n.starts,'HH24:MI') as clock
            from next_classes n where n.begins>localtimestamp and n.begins<=localtimestamp+interval '10 minutes'
            """);
        for(var r:rows){
            if(db.update("insert into academic_dispatch(event_key) values(?) on conflict do nothing","slot/"+r.get("id")+"/"+r.get("begins"))==0)continue;
            var recipients=db.queryForList("select student_id from enrollments where course_id=? union select cast(? as bigint)",
                Long.class,r.get("course_id"),r.get("teacher_id"));
            for(Long id:recipients) if(id!=null) notices.bulletin(id,"Upcoming class",r.get("code")+" starts at "+r.get("clock")+" in "+r.get("room")+".");
        }
    }
}
