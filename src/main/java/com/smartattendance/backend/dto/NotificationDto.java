package com.smartattendance.backend.dto;

import com.smartattendance.backend.model.Notification;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.format.DateTimeFormatter;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NotificationDto {
    private Long id;
    private String title;
    private String message;
    private String type;
    private String timestamp;
    private boolean isRead;

    public static NotificationDto fromEntity(Notification n) {
        return NotificationDto.builder()
                .id(n.getId())
                .title(n.getTitle())
                .message(n.getMessage())
                .type(n.getType().name())
                .timestamp(n.getTimestamp().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME))
                .isRead(n.isRead())
                .build();
    }
}
