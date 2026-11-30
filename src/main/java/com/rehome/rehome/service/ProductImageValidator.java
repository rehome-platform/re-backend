package com.rehome.rehome.service;

import com.rehome.rehome.client.GeminiProductImageClient;
import com.rehome.rehome.client.GeminiProductImageClient.ImageKind;
import com.rehome.rehome.exception.AppException;
import com.rehome.rehome.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ProductImageValidator {
    private final GeminiProductImageClient gemini;

    public ImageKind validate(byte[] content, String contentType) {
        var kind = gemini.classify(content, contentType);
        if (kind == null) throw new AppException(ErrorCode.PRODUCT_IMAGE_VALIDATION_UNAVAILABLE);
        return switch (kind) {
            case TOP, BOTTOM -> kind;
            case DRESS, OTHER, UNCERTAIN -> throw new AppException(ErrorCode.PRODUCT_IMAGE_NOT_CLOTHING);
        };
    }
}
