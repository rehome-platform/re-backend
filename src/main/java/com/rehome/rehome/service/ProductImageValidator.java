package com.rehome.rehome.service;

import com.rehome.rehome.client.GeminiProductImageClient;
import com.rehome.rehome.client.GeminiProductImageClient.ImageKind;
import com.rehome.rehome.exception.AppException;
import com.rehome.rehome.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class ProductImageValidator {
    private final GeminiProductImageClient gemini;

    public ImageKind validate(byte[] content, String contentType) {
        ImageKind kind;
        try {
            kind = gemini.classify(content, contentType);
        } catch (AppException failure) {
            if (failure.getErrorCode() != ErrorCode.PRODUCT_IMAGE_VALIDATION_UNAVAILABLE) throw failure;
            log.warn("Product image classification unavailable; allowing upload without a clothing verdict");
            return ImageKind.UNCERTAIN;
        }
        if (kind == null) {
            log.warn("Product image classification returned no verdict; allowing upload without a clothing verdict");
            return ImageKind.UNCERTAIN;
        }
        return switch (kind) {
            case TOP, BOTTOM, DRESS -> kind;
            case OTHER, UNCERTAIN -> throw new AppException(ErrorCode.PRODUCT_IMAGE_NOT_CLOTHING);
        };
    }
}
