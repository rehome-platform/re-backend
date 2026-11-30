package com.rehome.rehome.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.rehome.rehome.component.PublicFileUrls;
import com.rehome.rehome.dto.response.ApiResponse;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class PublicFileUrlAdviceTest {
    @RestController static class FixtureController {
        @GetMapping("/fixture") ApiResponse<?> response() {
            var json = new ObjectMapper().createObjectNode();
            json.put("fileUrl", "http://localhost:8080/files/organization-documents/demo-legal-document.pdf");
            return ApiResponse.success(Map.of("photo", "http://localhost:8080/files/products/seed-tryon-top.png",
                    "external", "https://cdn.example.com/photo.png", "proposedChanges", json));
        }
    }

    @Test void azureResponsesUseTheRequestHostAndRewriteNestedJsonWithoutChangingExternalUrls() throws Exception {
        ObjectMapper mapper = JsonMapper.builder().addModule(new JavaTimeModule()).build();
        var mvc = MockMvcBuilders.standaloneSetup(new FixtureController())
                .setControllerAdvice(new PublicFileUrlAdvice(mapper, new PublicFileUrls("")))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(mapper)).build();
        mvc.perform(get("/fixture").with(request -> {
                    request.setScheme("https"); request.setServerName("demo-be.azurewebsites.net"); request.setServerPort(443);
                    return request;
                })).andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.photo").value("https://demo-be.azurewebsites.net/files/seed/tryon/top.png"))
                .andExpect(jsonPath("$.result.external").value("https://cdn.example.com/photo.png"))
                .andExpect(jsonPath("$.result.proposedChanges.fileUrl")
                        .value("https://demo-be.azurewebsites.net/files/organization-documents/demo-legal-document.pdf"));
    }
}
