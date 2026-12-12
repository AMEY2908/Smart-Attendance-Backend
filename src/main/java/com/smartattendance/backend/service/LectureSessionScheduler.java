package com.smartattendance.backend.service;
import com.smartattendance.backend.repository.LectureSessionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;
@Component @RequiredArgsConstructor @Slf4j
public class LectureSessionScheduler {
 private final LectureSessionRepository sessions;
 private final LectureSessionService service;
 @Scheduled(fixedDelay=5000)
 public void closeExpired() {
  for (var s : sessions.findByClosedAtIsNullAndClosesAtLessThanEqual(LocalDateTime.now())) {
   try { service.close(s.getId()); } catch (RuntimeException e) { log.error("Could not close lecture {}",s.getId(),e); }
  }
 }
}
