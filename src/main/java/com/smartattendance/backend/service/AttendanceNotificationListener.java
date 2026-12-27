package com.smartattendance.backend.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.event.TransactionPhase;

@Slf4j
@Component
@RequiredArgsConstructor
public class AttendanceNotificationListener {
    private final AttendanceNotificationWorker worker;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAttendanceMarked(AttendanceMarkedEvent event) {
        try { worker.marked(event); }
        catch (RuntimeException ex) { log.warn("Attendance notification failed"); }
        try { worker.lowAttendance(event); }
        catch (RuntimeException ex) { log.warn("Low attendance notification failed"); }
    }

    /** Students who never scan still need the low attendance warning. Runs in the background so closing stays quick. */
    @org.springframework.scheduling.annotation.Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onLectureClosed(LectureClosedEvent event) {
        for (Long student : event.absentStudentIds()) {
            try { worker.lowAttendance(new AttendanceMarkedEvent(student, event.courseId())); }
            catch (RuntimeException ex) { log.warn("Low attendance notification failed"); }
        }
    }
}
