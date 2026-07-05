package com.smartattendance.backend.dto;

import com.smartattendance.backend.model.Role;
import com.smartattendance.backend.model.User;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserDto {
    private Long id;
    private String email;
    private String name;
    private Role role;
    private String rollNumber;
    private String department;
    private Integer semester;
    private String employeeId;
    private String phoneNumber;

    public static UserDto fromEntity(User u) {
        return UserDto.builder()
                .id(u.getId())
                .email(u.getEmail())
                .name(u.getName())
                .role(u.getRole())
                .rollNumber(u.getRollNumber())
                .department(u.getDepartment())
                .semester(u.getSemester())
                .employeeId(u.getEmployeeId())
                .phoneNumber(u.getPhoneNumber())
                .build();
    }
}
