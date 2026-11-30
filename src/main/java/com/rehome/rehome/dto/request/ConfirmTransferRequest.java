package com.rehome.rehome.dto.request;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class ConfirmTransferRequest {
    @jakarta.validation.constraints.NotNull
    private java.util.UUID organizationId;
    @Deprecated
    private String partnerOrganizationName;
}