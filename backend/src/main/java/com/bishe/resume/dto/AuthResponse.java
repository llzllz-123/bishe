package com.bishe.resume.dto;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class AuthResponse {
    private String token;
    private Long userId;
    private String username;
    private String realName;
    private String role;
    private String phone;
    private String email;
    private Long companyId;
    private String companyName;
    private String hrTitle;
}
