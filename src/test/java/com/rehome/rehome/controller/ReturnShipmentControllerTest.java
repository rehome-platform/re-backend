package com.rehome.rehome.controller;

import com.rehome.rehome.dto.response.ShipmentLabelResponse;
import com.rehome.rehome.service.ReturnShipmentService;
import com.rehome.rehome.exception.ConflictException;
import com.rehome.rehome.exception.GlobalExceptionHandler;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ReturnShipmentControllerTest {
    @Test void unpaidReshipmentReturns409WithTheMobileAndWebErrorCode() throws Exception {
        var service = mock(ReturnShipmentService.class);
        UUID id = UUID.randomUUID();
        when(service.createReshipment(null, id)).thenThrow(new ConflictException(
                "Yêu cầu gửi lại hàng chưa được thanh toán phí.", "RETURN_SHIP_BACK_NOT_PAID"));
        var mvc = MockMvcBuilders.standaloneSetup(new ReturnShipmentController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver()).build();

        mvc.perform(post("/return-requests/{id}/reshipment", id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RETURN_SHIP_BACK_NOT_PAID"))
                .andExpect(jsonPath("$.isSuccess").value(false));
    }

    @Test void shipBackLabelMatchesTheWebUrlAndUsesTheOutboundShipment() throws Exception {
        var service = mock(ReturnShipmentService.class);
        UUID id = UUID.randomUUID();
        when(service.label(null, id, true, "A5")).thenReturn(
                new ShipmentLabelResponse(id.toString(), "GHN-OUTBOUND", "A5", "https://ghn.example/print/token"));
        var mvc = MockMvcBuilders.standaloneSetup(new ReturnShipmentController(service))
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver()).build();

        mvc.perform(get("/return-requests/{id}/ship-back/label", id).param("size", "A5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.printUrl").value("https://ghn.example/print/token"))
                .andExpect(jsonPath("$.result.ghnTrackingCode").value("GHN-OUTBOUND"))
                .andExpect(jsonPath("$.result.size").value("A5"));
        verify(service).label(null, id, true, "A5");
    }
}
