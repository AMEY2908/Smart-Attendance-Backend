package com.smartattendance.backend.service;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.*;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.util.concurrent.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;

@Service
@ConditionalOnProperty(name="app.push.enabled",havingValue="true")
public class PushDelivery {
    private static final org.slf4j.Logger log=org.slf4j.LoggerFactory.getLogger(PushDelivery.class);
    private final JdbcTemplate db;
    private final FirebaseApp app;
    private final ExecutorService sender=new ThreadPoolExecutor(1,3,30,TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(256),new ThreadPoolExecutor.AbortPolicy());

    public PushDelivery(JdbcTemplate db,@Value("${FIREBASE_PROJECT_ID}") String project) throws IOException {
        this.db=db;
        if(project.isBlank()) throw new IllegalStateException("Missing Firebase project ID");
        app=FirebaseApp.initializeApp(FirebaseOptions.builder()
            .setCredentials(GoogleCredentials.getApplicationDefault()).setProjectId(project)
            .setConnectTimeout(5000).setReadTimeout(10000).build(),"campus-attendance");
    }

    public record Notice(long userId) {}
    private record Device(String session,String token,String registration){
        @Override public String toString(){return "Device[redacted]";}
    }

    @TransactionalEventListener(fallbackExecution=true)
    public void committed(Notice event){
        try {
            sender.execute(()->{
                try { dispatch(event.userId()); }
                catch(RuntimeException e){log.warn("Push delivery unavailable");}
            });
        } catch(RejectedExecutionException e){log.warn("Push queue busy");}
    }

    private void dispatch(long userId){
        var devices=db.query("""
            select p.session_id,p.device_token,p.registration_id from push_devices p
            join auth_sessions a on a.id=p.session_id
            where a.user_id=? and not a.revoked and a.expires_at>?
            """,(r,i)->new Device(r.getString(1),r.getString(2),r.getString(3)),userId,System.currentTimeMillis());
        for(var d:devices){
            try {
                Message m=Message.builder().setToken(d.token())
                    .setAndroidConfig(AndroidConfig.builder().setTtl(300000L).build())
                    .putData("registration",d.registration()).putData("kind","inbox").build();
                FirebaseMessaging.getInstance(app).send(m);
            } catch(FirebaseMessagingException e){
                if(e.getMessagingErrorCode()==MessagingErrorCode.UNREGISTERED)
                    db.update("delete from push_devices where session_id=? and registration_id=?",d.session(),d.registration());
                else log.warn("Push delivery failed ({})",e.getMessagingErrorCode());
            }
        }
    }

    @PreDestroy public void close(){sender.shutdownNow();app.delete();}
}
