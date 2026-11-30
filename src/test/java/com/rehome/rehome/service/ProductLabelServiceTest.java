package com.rehome.rehome.service;

import com.rehome.rehome.component.AuditLogger;
import com.rehome.rehome.dto.request.ProductLabelBatchRequest;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.enums.*;
import com.rehome.rehome.entity.marketplace.*;
import com.rehome.rehome.exception.*;
import com.rehome.rehome.repository.ProductRepository;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProductLabelServiceTest {
    @Mock ProductRepository products;
    @Mock SkuLabelPdfService pdf;
    @Mock AuditLogger audit;
    @InjectMocks ProductLabelService service;
    Account moderator;
    Product first, second;
    @BeforeEach void setup() {
        var warehouse = Warehouse.builder().id(UUID.randomUUID()).build();
        moderator = Account.builder().id(UUID.randomUUID()).role(Role.MODERATOR).warehouse(warehouse).build();
        first = Product.builder().id("SKU-1").name("Áo").warehouse(warehouse).status(ProductStatus.ON_SALE)
                .createdAt(Instant.now().minusSeconds(3*86400)).build();
        second = Product.builder().id("SKU-2").name("Quần").warehouse(warehouse).status(ProductStatus.WAREHOUSE).build();
    }
    @Test void download_preservesSelectionOrderAndDoesNotMarkPrinted() {
        when(products.findAllById(List.of("SKU-2", "SKU-1"))).thenReturn(List.of(first, second));
        when(pdf.generateA4(List.of(second, first))).thenReturn(new byte[]{1,2});
        assertThat(service.download(moderator,new ProductLabelBatchRequest(List.of("SKU-2", "SKU-1", "SKU-2"))))
                .containsExactly((byte)1,(byte)2);
        assertThat(first.getLabelPrintedAt()).isNull();
        verify(products,never()).save(any());
        verifyNoInteractions(audit);
    }
    @Test void crossWarehouseBatchIsRejectedBeforePdfOrUpdates() {
        second.setWarehouse(Warehouse.builder().id(UUID.randomUUID()).build());
        when(products.findAllForLabelUpdate(anyCollection())).thenReturn(List.of(first,second));
        assertThatThrownBy(()->service.markPrinted(moderator,new ProductLabelBatchRequest(List.of("SKU-1","SKU-2"))))
                .isInstanceOf(AppException.class).extracting("errorCode").isEqualTo(ErrorCode.PRODUCT_NOT_IN_YOUR_WAREHOUSE);
        assertThat(first.getLabelPrintedAt()).isNull();
        verify(products,never()).save(any());verifyNoInteractions(pdf,audit);
    }
    @Test void missingProductRejectsWholeBatch() {
        when(products.findAllById(anyCollection())).thenReturn(List.of(first));
        assertThatThrownBy(()->service.download(moderator,new ProductLabelBatchRequest(List.of("SKU-1","missing"))))
                .isInstanceOf(AppException.class).extracting("errorCode").isEqualTo(ErrorCode.PRODUCT_NOT_FOUND);
        verifyNoInteractions(pdf);
    }
    @Test void markPrintedIsPersistentAndIdempotent() {
        when(products.findAllForLabelUpdate(anyCollection())).thenReturn(List.of(first));
        var request=new ProductLabelBatchRequest(List.of("SKU-1"));
        var response=service.markPrinted(moderator,request);
        Instant marked=first.getLabelPrintedAt();
        assertThat(marked).isNotNull();assertThat(first.getLabelPrintedBy()).isEqualTo(moderator.getId());
        assertThat(response.getFirst().labelPrintedAt()).isEqualTo(marked);
        service.markPrinted(moderator,request);
        assertThat(first.getLabelPrintedAt()).isEqualTo(marked);
        verify(products,times(1)).save(first);
        verify(audit,times(1)).logOperation(moderator,"PRINT_PRODUCT_LABEL","PRODUCT","SKU-1","PRINTED");
    }
    @Test void pendingIncludesOldUnprintedStock() {
        when(products.findUnprintedLabels(eq(moderator.getWarehouse().getId()),anyCollection(),any()))
                .thenReturn(new PageImpl<>(List.of(first)));
        var result=service.pending(moderator,0,20);
        assertThat(result).isNotNull();
        verify(products).findUnprintedLabels(eq(moderator.getWarehouse().getId()),
                eq(List.of(ProductStatus.ON_SALE,ProductStatus.WAREHOUSE,ProductStatus.RESERVED)),any());
    }
    @Test void invalidBatchIsRejectedBeforeRepository() {
        assertThatThrownBy(()->service.download(moderator,new ProductLabelBatchRequest(List.of())))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(products,pdf,audit);
    }
    @Test void memberCannotUseLabelService() {
        moderator.setRole(Role.MEMBER);
        assertThatThrownBy(()->service.download(moderator,new ProductLabelBatchRequest(List.of("SKU-1"))))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        verifyNoInteractions(products,pdf,audit);
    }
}
