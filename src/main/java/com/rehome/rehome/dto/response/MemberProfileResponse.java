package com.rehome.rehome.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MemberProfileResponse {
    private UUID accountId;
    private String email;
    private String phone;
    private String fullName;
    private String avatarUrl;
    private String memberCode;
    private boolean emailVerified;
    /**
     * false với tài khoản Google chưa đặt mật khẩu: mobile hiện "Tạo mật khẩu" (qua luồng OTP
     * FORGOT_PASSWORD sẵn có) thay cho "Đổi mật khẩu".
     */
    private boolean hasPassword;
    private Instant createdAt;
    private String dateOfBirth;
}