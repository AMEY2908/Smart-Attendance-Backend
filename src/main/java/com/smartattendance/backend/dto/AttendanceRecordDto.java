package com.smartattendance.backend.dto;

import com.smartattendance.backend.model.AttendanceRecord;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.format.DateTimeFormatter;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AttendanceRecordDto {
    private Long id;
    private String studentName;
    private String courseName;
    private String courseCode;
    private String status;
    private String date;
    private String time;

    public static AttendanceRecordDto fromEntity(AttendanceRecord r) {
        return AttendanceRecordDto.builder()
                .id(r.getId())
                .studentName(r.getStudent().getName())
                .courseName(r.getCourse().getName())
                .courseCode(r.getCourse().getCode())
                .status(r.getStatus().name())
                .date(r.getMarkedAt().format(DateTimeFormatter.ofPattern("yyyy-MM-dd")))
                .time(r.getMarkedAt().format(DateTimeFormatter.ofPattern("hh:mm a")))
                .build();
    }
}
