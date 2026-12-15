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
        catch (RuntimeException ex) { log.warn("Attendance notification failed", ex); }
        try { worker.lowAttendance(event); }
        catch (RuntimeException ex) { log.warn("Low attendance notification failed", ex); }
    }
}
