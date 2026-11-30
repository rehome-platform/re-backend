package com.rehome.rehome.controller;

import com.rehome.rehome.client.GeminiProductImageClient;
import com.rehome.rehome.client.GeminiProductImageClient.ImageKind;
import com.rehome.rehome.exception.AppException;
import com.rehome.rehome.exception.ErrorCode;
import com.rehome.rehome.exception.GlobalExceptionHandler;
import com.rehome.rehome.service.FileStorageService;
import com.rehome.rehome.service.ProductImageValidator;
import com.rehome.rehome.serviceImpl.FileUploadServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.web.client.RestClient;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Exercises the HTTP response contract, validator and storage boundary without live Gemini calls. */
@ExtendWith(MockitoExtension.class)
class ProductImageUploadTest {
    @Mock GeminiProductImageClient gemini;
    @Mock FileStorageService storage;
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        var service = new FileUploadServiceImpl(storage, new ProductImageValidator(gemini), 1024, 3);
        mvc = MockMvcBuilders.standaloneSetup(new FileUploadController(service))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @ParameterizedTest
    @EnumSource(value = ImageKind.class, names = {"TOP", "BOTTOM", "DRESS"})
    void validGarmentReturnsExistingUploadedFilePayload(ImageKind kind) throws Exception {
        when(gemini.classify(any(), eq("image/jpeg"))).thenReturn(kind);
        when(storage.store(anyString(), any(), eq("image/jpeg"))).thenReturn("https://cdn.test/shirt.jpg");

        mvc.perform(multipart("/uploads").file(image("file", "shirt.jpg")).param("folder", "PRODUCTS"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.url").value("https://cdn.test/shirt.jpg"))
                .andExpect(jsonPath("$.result.originalFileName").value("shirt.jpg"))
                .andExpect(jsonPath("$.result.contentType").value("image/jpeg"))
                .andExpect(jsonPath("$.result.sizeBytes").value(3));
    }

    @Test
    void nonClothingReturnsSpecific400CodeWithoutStoringFile() throws Exception {
        when(gemini.classify(any(), anyString())).thenReturn(ImageKind.OTHER);

        mvc.perform(multipart("/uploads").file(image("file", "bicycle.jpg")).param("folder", "PRODUCTS"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("PRODUCT_IMAGE_NOT_CLOTHING"))
                .andExpect(jsonPath("$.message").value(ErrorCode.PRODUCT_IMAGE_NOT_CLOTHING.getDefaultMessage()));
        verifyNoInteractions(storage);
    }

    @Test
    void batchProviderFailureAllowsBothImagesToBeStored() throws Exception {
        when(gemini.classify(any(), anyString())).thenReturn(ImageKind.TOP)
                .thenThrow(new AppException(ErrorCode.PRODUCT_IMAGE_VALIDATION_UNAVAILABLE));
        when(storage.store(anyString(), any(), eq("image/jpeg"))).thenReturn("https://cdn.test/image.jpg");

        mvc.perform(multipart("/uploads/batch").file(image("files", "first.jpg"))
                        .file(image("files", "second.jpg")).param("folder", "PRODUCTS"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.length()").value(2));
        verify(storage, times(2)).store(anyString(), any(), eq("image/jpeg"));
    }

    @Test
    void missingApiKeyAllowsUploadWithoutCallingGemini() throws Exception {
        var missingKeyClient = new GeminiProductImageClient(RestClient.builder(), new ObjectMapper(), "", "test-model", 3, 15);
        var service = new FileUploadServiceImpl(storage, new ProductImageValidator(missingKeyClient), 1024, 3);
        mvc = MockMvcBuilders.standaloneSetup(new FileUploadController(service))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        when(storage.store(anyString(), any(), eq("image/jpeg"))).thenReturn("https://cdn.test/dress.jpg");

        mvc.perform(multipart("/uploads").file(image("file", "dress.jpg")).param("folder", "PRODUCTS"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.result.url").value("https://cdn.test/dress.jpg"));
        verifyNoInteractions(gemini);
    }

    @Test
    void acceptedWornTrousersAreStoredUnchangedAfterClassification() throws Exception {
        var original = image("file", "person.jpg");
        when(gemini.classify(any(), anyString())).thenReturn(ImageKind.BOTTOM);
        when(storage.store(anyString(), any(), eq("image/jpeg"))).thenReturn("https://cdn.test/person.jpg");

        mvc.perform(multipart("/uploads").file(original).param("folder", "PRODUCTS"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.url").value("https://cdn.test/person.jpg"))
                .andExpect(jsonPath("$.result.contentType").value("image/jpeg"))
                .andExpect(jsonPath("$.result.sizeBytes").value(original.getSize()));
        verify(gemini).classify(original.getBytes(), "image/jpeg");
        verifyNoMoreInteractions(gemini);
        verify(storage).store(endsWith(".jpg"), eq(original.getBytes()), eq("image/jpeg"));
    }

    private MockMultipartFile image(String partName, String name) {
        return new MockMultipartFile(partName, name, "image/jpeg", new byte[]{(byte) 0xff, (byte) 0xd8, (byte) 0xff});
    }
}
