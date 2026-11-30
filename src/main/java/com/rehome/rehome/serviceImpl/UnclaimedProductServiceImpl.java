package com.rehome.rehome.serviceImpl;

import com.rehome.rehome.component.AuditLogger;
import com.rehome.rehome.entity.enums.WarehouseAuditGroup;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.rehome.rehome.dto.request.ConfirmTransferRequest;
import com.rehome.rehome.dto.response.ProductStatusResponse;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.enums.ProductStatus;
import com.rehome.rehome.entity.marketplace.Product;
import com.rehome.rehome.entity.marketplace.Warehouse;
import com.rehome.rehome.exception.AppException;
import com.rehome.rehome.exception.ErrorCode;
import com.rehome.rehome.repository.ProductRepository;
import com.rehome.rehome.service.UnclaimedProductService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UnclaimedProductServiceImpl implements UnclaimedProductService {
    private final AuditLogger auditLogger;

    private final ProductRepository productRepository;
    private final com.rehome.rehome.repository.OrganizationProfileRepository organizationProfileRepository;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional
    public ProductStatusResponse confirmTransfer(String productId, ConfirmTransferRequest req, Account moderator) {
        if (req == null || req.getOrganizationId() == null) {
            throw new com.rehome.rehome.exception.BadRequestException("organizationId là bắt buộc.");
        }
        var recipient = organizationProfileRepository.findById(req.getOrganizationId())
                .orElseThrow(() -> new AppException(ErrorCode.ORGANIZATION_PROFILE_NOT_FOUND));
        if (recipient.getVerificationStatus() != com.rehome.rehome.entity.enums.VerificationStatus.VERIFIED
                || (recipient.getAccount() != null && recipient.getAccount().getStatus()
                    == com.rehome.rehome.entity.enums.AccountStatus.BANNED)) {
            throw new com.rehome.rehome.exception.ConflictException(
                    "Tổ chức nhận hàng phải đã được xác minh và đang hoạt động.", "ORGANIZATION_NOT_VERIFIED");
        }
        String partner = recipient.getDisplayName();

        Warehouse warehouse = moderator.getWarehouse();
        if (warehouse == null) {
            throw new AppException(ErrorCode.MODERATOR_NO_WAREHOUSE);
        }

        // Khóa dòng sản phẩm để không xác nhận chuyển giao 2 lần
        Product product = productRepository.findByIdForUpdate(productId)
                .orElseThrow(() -> new AppException(ErrorCode.PRODUCT_NOT_FOUND));

        if (!product.getWarehouse().getId().equals(warehouse.getId())) {
            throw new AppException(ErrorCode.PRODUCT_NOT_IN_YOUR_WAREHOUSE);
        }
        if (product.getStatus() != ProductStatus.UNCLAIMED) {
            throw new AppException(ErrorCode.PRODUCT_NOT_UNCLAIMED);
        }

        ProductStatus previous = product.getStatus();
        product.setDonatedToOrganizationId(recipient.getAccountId());
        product.setStatus(ProductStatus.DONATED);
        productRepository.save(product);

        ObjectNode detail = objectMapper.createObjectNode();
        detail.put("organizationId", recipient.getAccountId().toString());
        detail.put("partnerOrganizationName", partner);
        detail.put("previousStatus", previous.name());
        detail.put("newStatus", ProductStatus.DONATED.name());
        // label là phần duy nhất của detail được hiện ở lịch sử kho
        detail.put("label", product.getId());
        auditLogger.logWarehouse(moderator, product.getWarehouse(), WarehouseAuditGroup.INVENTORY,
                "CONFIRM_UNCLAIMED_TRANSFER", "PRODUCT", product.getId(), "TRANSFERRED", detail);

        return ProductStatusResponse.builder()
                .id(product.getId())
                .status(product.getStatus())
                .build();
    }
}