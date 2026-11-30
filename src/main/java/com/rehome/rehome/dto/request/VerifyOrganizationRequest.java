package com.rehome.rehome.dto.request;
import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;
@Getter @Setter
public class VerifyOrganizationRequest {
    @JsonAlias("verificationNote")
    @Size(max = 4000, message = "note tối đa 4000 ký tự.")
    private String note;
}
