package com.rehome.rehome.serviceImpl;

import com.rehome.rehome.dto.request.CreateBrandRequest;
import com.rehome.rehome.dto.request.UpdateBrandRequest;
import com.rehome.rehome.dto.response.BrandResponse;
import com.rehome.rehome.dto.response.CatalogStatusResponse;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.enums.CatalogStatus;
import com.rehome.rehome.entity.marketplace.Brand;
import com.rehome.rehome.exception.AppException;
import com.rehome.rehome.exception.ErrorCode;
import com.rehome.rehome.repository.BrandRepository;
import com.rehome.rehome.repository.ConsignmentFormRepository;
import com.rehome.rehome.repository.ProductRepository;
import com.rehome.rehome.service.BrandService;
import com.rehome.rehome.util.CatalogStatusParser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class BrandServiceImpl implements BrandService {

    private final com.rehome.rehome.component.AuditLogger auditLogger;
    private final BrandRepository brandRepository;
    private final ProductRepository productRepository;
    private final ConsignmentFormRepository consignmentFormRepository;

    private static String normalizeCountry(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    @Override
    @Transactional
    public BrandResponse create(CreateBrandRequest request) {
        String name = request.getName().trim().replaceAll("\\s+", " ");

        if (brandRepository.existsByNameIgnoreCase(name)) {
            throw new AppException(ErrorCode.BRAND_NAME_ALREADY_EXISTS);           // 409
        }

        Brand brand = brandRepository.save(Brand.builder()
                .name(name)
                .country(normalizeCountry(request.getCountry()))
                .status(CatalogStatus.ACTIVE)
                .build());

        auditLogger.logCurrentOperation("CREATE_BRAND", "BRAND", brand.getId(), "SUCCESS");
        return new BrandResponse(brand.getId(), brand.getName(), brand.getCountry(), brand.getStatus());
    }

    @Override
    @Transactional
    public BrandResponse update(UUID id, UpdateBrandRequest request) {
        Brand brand = brandRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.BRAND_NOT_FOUND));              // 404

        String name = request.getName().trim().replaceAll("\\s+", " ");

        if (brandRepository.existsByNameIgnoreCaseAndIdNot(name, id)) {
            throw new AppException(ErrorCode.BRAND_NAME_ALREADY_EXISTS);                      // 409
        }

        brand.setName(name);
        if (request.getCountry() != null) brand.setCountry(normalizeCountry(request.getCountry()));
        if (request.getStatus() != null) {
            brand.setStatus(request.getStatus());
        }
        brandRepository.save(brand);
        auditLogger.logCurrentOperation("UPDATE_BRAND", "BRAND", brand.getId(), "SUCCESS");

        return new BrandResponse(brand.getId(), brand.getName(), brand.getCountry(), brand.getStatus());
    }

    @Override
    @Transactional
    public CatalogStatusResponse hide(UUID id) {
        Brand brand = brandRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.BRAND_NOT_FOUND));      // 404

        if (brand.getStatus() != CatalogStatus.HIDDEN) {
            brand.setStatus(CatalogStatus.HIDDEN);
            brandRepository.save(brand);
            auditLogger.logCurrentOperation("HIDE_BRAND", "BRAND", brand.getId(), "SUCCESS");
        }

        return new CatalogStatusResponse(brand.getStatus());
    }

    @Override
    @Transactional(readOnly = true)
    public List<BrandResponse> list(String status, Account account) {
        CatalogStatus s = CatalogStatusParser.parse(status, account);
        return brandRepository.findByStatusOrderByNameAsc(s).stream()
                .map(b -> new BrandResponse(b.getId(), b.getName(), b.getCountry(), b.getStatus()))
                .toList();
    }

    @Override
    @Transactional
    public void delete(UUID id) {
        Brand brand = brandRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.BRAND_NOT_FOUND));      // 404

        // Product và ConsignmentForm đều có FK brand_id NOT NULL: còn dùng thì không xóa được
        if (productRepository.existsByBrand_Id(id) || consignmentFormRepository.existsByBrand_Id(id)) {
            throw new AppException(ErrorCode.BRAND_IN_USE);                           // 409
        }

        brandRepository.delete(brand);
        auditLogger.logCurrentOperation("DELETE_BRAND", "BRAND", brand.getId(), "SUCCESS");
    }
}