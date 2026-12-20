package com.rehome.rehome.util;

import com.rehome.rehome.entity.marketplace.Order;
import com.rehome.rehome.entity.marketplace.OrderItem;
import com.rehome.rehome.entity.marketplace.Product;
import com.rehome.rehome.entity.marketplace.Warehouse;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class GhnWaybillSupportTest {

    @Test
    void generateFallbackTrackingCode_producesNatural7CharCodeDistinctFromReal6CharGhnCodes() {
        UUID id = UUID.fromString("12345678-1234-4234-8234-1234567890ab");

        String orderCode = GhnWaybillSupport.generateFallbackTrackingCode("ORDER", id);
        String returnCode = GhnWaybillSupport.generateFallbackTrackingCode("RETURN", id);
        String shipBackCode = GhnWaybillSupport.generateFallbackTrackingCode("SHIP_BACK", id);

        assertThat(orderCode).matches("^L9[A-Z0-9]{5}$").hasSize(7);
        assertThat(returnCode).matches("^L9[A-Z0-9]{5}$").hasSize(7);
        assertThat(shipBackCode).matches("^L9[A-Z0-9]{5}$").hasSize(7);
        assertThat(orderCode).isEqualTo(GhnWaybillSupport.generateFallbackTrackingCode("ORDER", id));
        assertThat(orderCode).isNotEqualTo(returnCode).isNotEqualTo(shipBackCode);

        assertThat(GhnWaybillSupport.isFallbackTrackingCode(orderCode)).isTrue();
        assertThat(GhnWaybillSupport.isFallbackTrackingCode("LOCAL-RT-12345678")).isTrue();
        assertThat(GhnWaybillSupport.isFallbackTrackingCode("LY37MM")).isFalse();
        assertThat(GhnWaybillSupport.isFallbackTrackingCode("LY3GNE")).isFalse();
    }

    @Test
    void signAndVerifyToken_rejectsTamperedValues() {
        UUID id = UUID.randomUUID();
        String token = GhnWaybillSupport.signToken("secret-key", GhnWaybillSupport.SCOPE_ORDER, id, "L9A4K7M");

        assertThat(token).hasSize(32);
        assertThat(GhnWaybillSupport.verifyToken("secret-key", GhnWaybillSupport.SCOPE_ORDER, id, "L9A4K7M", token))
                .isTrue();
        assertThat(GhnWaybillSupport.verifyToken("secret-key", GhnWaybillSupport.SCOPE_RETURN_PICKUP, id, "L9A4K7M", token))
                .isFalse();
        assertThat(GhnWaybillSupport.verifyToken("secret-key", GhnWaybillSupport.SCOPE_ORDER, id, "L9ZZZZZ", token))
                .isFalse();
        assertThat(GhnWaybillSupport.verifyToken("wrong-key", GhnWaybillSupport.SCOPE_ORDER, id, "L9A4K7M", token))
                .isFalse();
    }

    @Test
    void renderWaybillHtml_looksNormalWithoutDemoLabelsAndEscapesHtml() {
        Warehouse warehouse = Warehouse.builder()
                .name("Điểm ký gửi ReHome TP.HCM")
                .phone("02838225566")
                .address("123 Nguyễn Thị Thập")
                .wardName("Phường Tân Mỹ")
                .provinceName("Hồ Chí Minh")
                .build();
        Order order = Order.builder()
                .id(UUID.randomUUID())
                .orderNo("OD-2026-000031")
                .ghnTrackingCode("L9A4K7M")
                .warehouse(warehouse)
                .shippingRecipientName("Nguyễn <script>alert(1)</script>")
                .shippingPhone("0900000011")
                .shippingAddressDetail("12 Nguyễn Huệ")
                .shippingWardName("Phường Sài Gòn")
                .shippingProvinceName("Hồ Chí Minh")
                .subtotal(new BigDecimal("150000"))
                .shippingFee(new BigDecimal("20900"))
                .discountAmount(new BigDecimal("15000"))
                .totalAmount(new BigDecimal("155900"))
                .paymentMethod(com.rehome.rehome.entity.enums.OrderPaymentMethod.WALLET)
                .buyerNote("Giao giờ hành chính")
                .shipmentCreatedAt(Instant.parse("2026-12-19T09:00:00Z"))
                .expectedDeliveryDate(Instant.parse("2026-12-22T09:00:00Z"))
                .build();
        Product product = Product.builder().id("HCM-AT-000001").name("Áo thun Uniqlo").size("M").build();
        OrderItem item = OrderItem.builder().product(product).priceAtOrder(new BigDecimal("150000")).build();

        String html = GhnWaybillSupport.renderWaybillHtml(GhnWaybillSupport.fromOrder(order, List.of(item)), "printA5");

        assertThat(html).contains("L9A4K7M")
                .contains("data:image/png;base64,")
                .doesNotContain("data:image/webp;base64,")
                .contains("OD-2026-000031")
                .contains("Điểm ký gửi ReHome TP.HCM")
                .contains("Áo thun Uniqlo")
                .contains("(Size M)")
                .contains("HCM-AT-000001")
                .contains("150.000 đ")
                .contains("20.900 đ")
                .contains("-15.000 đ")
                .contains("155.900 đ")
                .contains("Đã thanh toán (Ví ReHome)")
                .contains("Giao giờ hành chính")
                .contains("Hàng hóa (Tổng SL: 1)")
                .contains("0 VND")
                .contains("Chuyển hoàn sau 3 lần phát")
                .contains("&lt;script&gt;alert(1)&lt;/script&gt;")
                .doesNotContain("<script>alert(1)</script>")
                .doesNotContainIgnoringCase("DEMO")
                .doesNotContainIgnoringCase("SANDBOX")
                .doesNotContainIgnoringCase("dự phòng")
                .doesNotContainIgnoringCase("mô phỏng");
    }
}
