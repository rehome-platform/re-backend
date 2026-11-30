package com.rehome.rehome.service;

import com.rehome.rehome.component.AuditLogger;
import com.rehome.rehome.dto.request.ProductLabelBatchRequest;
import com.rehome.rehome.dto.response.PageResponse;
import com.rehome.rehome.dto.response.ProductLabelItemResponse;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.enums.ProductStatus;
import com.rehome.rehome.entity.enums.Role;
import com.rehome.rehome.entity.marketplace.Product;
import com.rehome.rehome.exception.AppException;
import com.rehome.rehome.exception.BadRequestException;
import com.rehome.rehome.exception.ErrorCode;
import com.rehome.rehome.repository.ProductRepository;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @RequiredArgsConstructor
public class ProductLabelService {
    private final ProductRepository products;
    private final SkuLabelPdfService pdf;
    private final AuditLogger audit;

    @Transactional(readOnly = true)
    public PageResponse<ProductLabelItemResponse> pending(Account moderator, int page, int size) {
        UUID warehouse = warehouse(moderator);
        var result = products.findUnprintedLabels(warehouse,
                List.of(ProductStatus.ON_SALE, ProductStatus.WAREHOUSE, ProductStatus.RESERVED),
                PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size)),
                        Sort.by("createdAt").ascending().and(Sort.by("id").ascending())));
        return PageResponse.from(result.map(ProductLabelItemResponse::from));
    }

    @Transactional(readOnly = true)
    public byte[] download(Account moderator, ProductLabelBatchRequest request) {
        UUID warehouse = warehouse(moderator);
        List<String> ids = ids(request);
        return pdf.generateA4(orderedAndAuthorized(ids, products.findAllById(ids), warehouse));
    }

    @Transactional
    public List<ProductLabelItemResponse> markPrinted(Account moderator, ProductLabelBatchRequest request) {
        UUID warehouse = warehouse(moderator);
        List<String> ids = ids(request);
        List<Product> batch = orderedAndAuthorized(ids, products.findAllForLabelUpdate(ids), warehouse);
        Instant now = Instant.now();
        for (Product p : batch) {
            if (p.getLabelPrintedAt() == null) {
                p.setLabelPrintedAt(now);
                p.setLabelPrintedBy(moderator.getId());
                products.save(p);
                audit.logOperation(moderator, "PRINT_PRODUCT_LABEL", "PRODUCT", p.getId(), "PRINTED");
            }
        }
        return batch.stream().map(ProductLabelItemResponse::from).toList();
    }

    private List<String> ids(ProductLabelBatchRequest request) {
        if (request == null || request.productIds() == null || request.productIds().isEmpty()
                || request.productIds().size() > 100
                || request.productIds().stream().anyMatch(id -> id == null || id.isBlank())) {
            throw new BadRequestException("productIds cần từ 1 đến 100 SKU không rỗng.");
        }
        return request.productIds().stream().map(String::strip).distinct().toList();
    }

    private List<Product> orderedAndAuthorized(List<String> ids, List<Product> found, UUID warehouse) {
        Map<String, Product> indexed = found.stream().collect(Collectors.toMap(Product::getId, p -> p));
        List<Product> ordered = new ArrayList<>();
        for (String id : ids) {
            Product p = indexed.get(id);
            if (p == null) throw new AppException(ErrorCode.PRODUCT_NOT_FOUND);
            if (p.getWarehouse() == null || !warehouse.equals(p.getWarehouse().getId())) {
                throw new AppException(ErrorCode.PRODUCT_NOT_IN_YOUR_WAREHOUSE);
            }
            ordered.add(p);
        }
        return ordered;
    }

    private UUID warehouse(Account moderator) {
        if (moderator == null || moderator.getRole() != Role.MODERATOR) throw new AccessDeniedException("Chỉ Moderator được in tem.");
        if (moderator.getWarehouse() == null) throw new AppException(ErrorCode.MODERATOR_NO_WAREHOUSE);
        return moderator.getWarehouse().getId();
    }
}
