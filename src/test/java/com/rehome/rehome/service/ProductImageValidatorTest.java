package com.rehome.rehome.service;

import com.rehome.rehome.client.GeminiProductImageClient;
import com.rehome.rehome.client.GeminiProductImageClient.ImageKind;
import com.rehome.rehome.exception.AppException;
import com.rehome.rehome.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProductImageValidatorTest {
    @Mock GeminiProductImageClient gemini;
    @InjectMocks ProductImageValidator validator;
    private final byte[] image = {1, 2, 3};

    @ParameterizedTest
    @EnumSource(value = ImageKind.class, names = {"TOP", "BOTTOM", "DRESS"})
    void allSupportedGarmentsAreAccepted(ImageKind kind) {
        when(gemini.classify(image, "image/jpeg")).thenReturn(kind);
        assertThatCode(() -> validator.validate(image, "image/jpeg")).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @EnumSource(value = ImageKind.class, names = {"OTHER", "UNCERTAIN"})
    void otherAndUnclearImagesAreRejected(ImageKind kind) {
        when(gemini.classify(image, "image/jpeg")).thenReturn(kind);
        assertThatThrownBy(() -> validator.validate(image, "image/jpeg"))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.PRODUCT_IMAGE_NOT_CLOTHING));
    }

    @Test void missingVerdictBlocksUpload() {
        when(gemini.classify(image, "image/jpeg")).thenReturn(null);
        assertThatThrownBy(() -> validator.validate(image, "image/jpeg"))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.PRODUCT_IMAGE_VALIDATION_UNAVAILABLE));
    }

    @Test void providerUnavailableBlocksUpload() {
        when(gemini.classify(image, "image/jpeg"))
                .thenThrow(new AppException(ErrorCode.PRODUCT_IMAGE_VALIDATION_UNAVAILABLE));
        assertThatThrownBy(() -> validator.validate(image, "image/jpeg"))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.PRODUCT_IMAGE_VALIDATION_UNAVAILABLE));
    }

    @Test void fileSizeAndOtherApplicationErrorsAreNotIgnored() {
        when(gemini.classify(image, "image/jpeg")).thenThrow(new AppException(ErrorCode.FILE_TOO_LARGE));
        assertThatThrownBy(() -> validator.validate(image, "image/jpeg"))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.FILE_TOO_LARGE));
    }

    @Test void fileSizeApplicationErrorsAreNotIgnored() {
        when(gemini.classify(image, "image/jpeg")).thenThrow(new AppException(ErrorCode.FILE_TOO_LARGE));
        assertThatThrownBy(() -> validator.validate(image, "image/jpeg"))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.FILE_TOO_LARGE));
    }
}
