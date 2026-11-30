package com.rehome.rehome.dto.response;

import com.rehome.rehome.entity.enums.ProductStatus;
import com.rehome.rehome.entity.marketplace.Product;
import java.time.Instant;

public record ProductLabelItemResponse(String id, String name, ProductStatus status,
        Instant stockInDate, Instant labelPrintedAt) {
    public static ProductLabelItemResponse from(Product p) {
        return new ProductLabelItemResponse(p.getId(), p.getName(), p.getStatus(), p.getCreatedAt(), p.getLabelPrintedAt());
    }
}
