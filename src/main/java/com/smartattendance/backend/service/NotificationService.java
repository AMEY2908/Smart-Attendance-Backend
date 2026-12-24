package com.smartattendance.backend.service;

import com.smartattendance.backend.dto.NotificationDto;
import com.smartattendance.backend.model.Course;
import com.smartattendance.backend.model.Notification;
import com.smartattendance.backend.model.NotificationType;
import com.smartattendance.backend.model.User;
import com.smartattendance.backend.repository.NotificationRepository;
import com.smartattendance.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final org.springframework.context.ApplicationEventPublisher events;

    public void requestUpdate(long userId, boolean submitted) {
        userRepository.findById(userId).ifPresent(user -> save(user,
            submitted ? "Request received" : "Request reviewed",
            submitted ? "Open Requests to review a new submission." : "Open Calendar and select Requests for the decision.",
            NotificationType.GENERAL));
    }

    public List<NotificationDto> getForUser(Long userId) {
        return notificationRepository.findByUserIdOrderByTimestampDesc(userId).stream()
                .map(NotificationDto::fromEntity)
                .toList();
    }

    public void markAllRead(Long userId) {
        var notifications = notificationRepository.findByUserIdOrderByTimestampDesc(userId);
        notifications.forEach(n -> n.setRead(true));
        notificationRepository.saveAll(notifications);
    }

    public void notifyAttendanceMarked(User student, Course course) {
        save(student,
                "Attendance Marked",
                "You've been marked present for " + course.getName() + ".",
                NotificationType.ATTENDANCE_MARKED);
    }

    public void notifyQrGenerated(User student, Course course) {
        save(student,
                "QR Code Active",
                "A new QR code is live for " + course.getName() + ". Scan before the session expires.",
                NotificationType.QR_GENERATED);
    }

    public boolean recentlyWarned(User student, Course course) {
        return notificationRepository.existsByUserIdAndTypeAndMessageStartingWithAndTimestampAfter(
                student.getId(), NotificationType.LOW_ATTENDANCE,
                "Your attendance in " + course.getName() + " is ", LocalDateTime.now().minusHours(24));
    }

    public void notifyLowAttendance(User student, Course course, double percentage,int target) {
        save(student,
                "⚠️ Low Attendance Alert",
                "Your attendance in " + course.getName() + " is " + percentage
                        + "%, below the required "+target+"%. Please attend classes regularly.",
                NotificationType.LOW_ATTENDANCE);
    }

    public void bulletin(long userId,String title,String message){
        userRepository.findById(userId).ifPresent(user->save(user,title,message,NotificationType.GENERAL));
    }

    private void save(User user, String title, String message, NotificationType type) {
        notificationRepository.save(
                Notification.builder()
                        .user(user)
                        .title(title)
                        .message(message)
                        .type(type)
                        .timestamp(LocalDateTime.now())
                        .isRead(false)
                        .build()
        );
        events.publishEvent(new PushDelivery.Notice(user.getId()));
    }
}
