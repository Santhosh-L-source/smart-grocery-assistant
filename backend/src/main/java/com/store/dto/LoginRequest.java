package com.store.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class LoginRequest {

    @NotBlank(message = "Employee or Admin ID is required")
    @Pattern(regexp = "^[A-Za-z0-9@_.-]{3,30}$", message = "Please enter a valid Employee or Admin ID")
    @JsonAlias({"username", "employee_id", "id", "userId", "user_id"})
    private String employeeId;

    private String password;

    public LoginRequest(String employeeId) {
        this.employeeId = employeeId;
    }

    public String getId() {
        return employeeId;
    }

    public void setId(String id) {
        if (this.employeeId == null || this.employeeId.isEmpty()) {
            this.employeeId = id;
        }
    }

    public String getUsername() {
        return employeeId;
    }

    public void setUsername(String username) {
        if (this.employeeId == null || this.employeeId.isEmpty()) {
            this.employeeId = username;
        }
    }
}
