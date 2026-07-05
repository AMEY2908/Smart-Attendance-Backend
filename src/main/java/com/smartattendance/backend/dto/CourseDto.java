package com.smartattendance.backend.dto;

import com.smartattendance.backend.model.Course;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CourseDto {
    private Long id;
    private String code;
    private String name;
    private String department;
    private Integer credits;
    private String teacherName;
    private String dayOfWeek;
    private String startTime;
    private String endTime;
    private String roomNumber;
    private String building;

    public static CourseDto fromEntity(Course c) {
        return CourseDto.builder()
                .id(c.getId())
                .code(c.getCode())
                .name(c.getName())
                .department(c.getDepartment())
                .credits(c.getCredits())
                .teacherName(c.getTeacher() != null ? c.getTeacher().getName() : null)
                .dayOfWeek(c.getDayOfWeek())
                .startTime(c.getStartTime())
                .endTime(c.getEndTime())
                .roomNumber(c.getRoomNumber())
                .building(c.getBuilding())
                .build();
    }
}
