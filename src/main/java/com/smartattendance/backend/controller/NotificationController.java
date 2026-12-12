package com.smartattendance.backend.controller;

import com.smartattendance.backend.dto.NotificationDto;
import com.smartattendance.backend.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final com.smartattendance.backend.security.AccessGuard guard;
    private final NotificationService notificationService;

    @GetMapping("/{userId}")
    public List<NotificationDto> getNotifications(@PathVariable Long userId) {
        guard.self(userId);
        return notificationService.getForUser(userId);
    }

    @PatchMapping("/{userId}/read-all")
    public void markAllRead(@PathVariable Long userId) {
        guard.self(userId);
        notificationService.markAllRead(userId);
    }
}
