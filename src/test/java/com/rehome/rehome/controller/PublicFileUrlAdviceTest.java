package com.rehome.rehome.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.rehome.rehome.component.PublicFileUrls;
import com.rehome.rehome.dto.response.ApiResponse;
import com.rehome.rehome.exception.GlobalExceptionHandler;
import java.util.List;
import java.util.Map;
import org.hibernate.LazyInitializationException;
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

        @GetMapping("/lazy-fixture") ApiResponse<?> lazy() {
            return ApiResponse.success(new LazyBody());
        }
    }

    /** Giống DTO giữ nguyên PersistentBag của entity: Jackson đọc nó sau khi Session đã đóng. */
    static class LazyBody {
        public List<String> getRatingImageUrls() {
            throw new LazyInitializationException(
                    "failed to lazily initialize a collection of role: Order.ratingImageUrls: could not initialize proxy - no Session");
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

    // B54: valueToTree gói lỗi serialize vào IllegalArgumentException, vốn bị map thành 404 "không tìm thấy".
    @Test void serializationFailureIsServerErrorNotNotFound() throws Exception {
        ObjectMapper mapper = JsonMapper.builder().addModule(new JavaTimeModule()).build();
        var mvc = MockMvcBuilders.standaloneSetup(new FixtureController())
                .setControllerAdvice(new PublicFileUrlAdvice(mapper, new PublicFileUrls("")), new GlobalExceptionHandler())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(mapper)).build();
        mvc.perform(get("/lazy-fixture"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500));
    }
}
