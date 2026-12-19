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

class DemoWaybillSupportTest {

    @Test
    void signAndVerifyToken_rejectsTamperedValues() {
        UUID orderId = UUID.randomUUID();
        String token = DemoWaybillSupport.signToken("secret-key", orderId, "LOCAL-OD-AABBCCDD");

        assertThat(token).hasSize(32);
        assertThat(DemoWaybillSupport.verifyToken("secret-key", orderId, "LOCAL-OD-AABBCCDD", token)).isTrue();
        assertThat(DemoWaybillSupport.verifyToken("secret-key", orderId, "LOCAL-OD-99999999", token)).isFalse();
        assertThat(DemoWaybillSupport.verifyToken("wrong-key", orderId, "LOCAL-OD-AABBCCDD", token)).isFalse();
        assertThat(DemoWaybillSupport.verifyToken("secret-key", orderId, "LOCAL-OD-AABBCCDD", "")).isFalse();
    }

    @Test
    void renderOrderWaybillHtml_includesOrderInfoAndEscapesHtml() {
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
                .ghnTrackingCode("LOCAL-OD-12345678")
                .warehouse(warehouse)
                .shippingRecipientName("Nguyễn <script>alert(1)</script>")
                .shippingPhone("0900000011")
                .shippingAddressDetail("12 Nguyễn Huệ")
                .shippingWardName("Phường Sài Gòn")
                .shippingProvinceName("Hồ Chí Minh")
                .shipmentCreatedAt(Instant.parse("2026-12-19T09:00:00Z"))
                .build();
        Product product = Product.builder().id("HCM-AT-000001").name("Áo thun Uniqlo").build();
        OrderItem item = OrderItem.builder().product(product).priceAtOrder(new BigDecimal("150000")).build();

        String html = DemoWaybillSupport.renderOrderWaybillHtml(order, List.of(item), "printA5");

        assertThat(html).contains("LOCAL-OD-12345678")
                .contains("OD-2026-000031")
                .contains("Điểm ký gửi ReHome TP.HCM")
                .contains("Áo thun Uniqlo")
                .contains("HCM-AT-000001")
                .contains("&lt;script&gt;alert(1)&lt;/script&gt;")
                .doesNotContain("<script>alert(1)</script>");
    }
}
