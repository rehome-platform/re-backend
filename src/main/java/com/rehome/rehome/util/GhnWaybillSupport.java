package com.rehome.rehome.util;

import com.rehome.rehome.entity.enums.OrderPaymentMethod;
import com.rehome.rehome.entity.enums.ShipBackPaymentMethod;
import com.rehome.rehome.entity.marketplace.Order;
import com.rehome.rehome.entity.marketplace.OrderItem;
import com.rehome.rehome.entity.marketplace.ReturnRequest;
import com.rehome.rehome.entity.marketplace.ShippingAddress;
import com.rehome.rehome.entity.marketplace.Warehouse;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import org.springframework.web.util.HtmlUtils;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Ho tro ma van don du phong 7 ky tu (L9XXXXX), ky token HMAC va dung phieu in kho A5/80x80/52x70
 * cho ca 3 chieu van chuyen khi GHN Staging gap su co va bat co {@code app.demo.ghn-simulator-enabled=true}.
 */
public final class GhnWaybillSupport {

    private static final String HMAC_ALG = "HmacSHA256";
    private static final String SAFE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final Pattern FALLBACK_CODE_PATTERN = Pattern.compile("^L9[A-Z0-9]{5}$");
    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public static final String SCOPE_ORDER = "order";
    public static final String SCOPE_RETURN_PICKUP = "return-pickup";
    public static final String SCOPE_RETURN_SHIP_BACK = "return-ship-back";

    private static final String GHN_LOGO_DATA_URI = loadDataUri("/waybill/ghn-logo.png", "image/png");

    private GhnWaybillSupport() {
    }

    public record WaybillData(
            String trackingCode,
            String orderNo,
            Instant createdAt,
            Instant expectedDeliveryAt,
            String fromName,
            String fromPhone,
            String fromAddress,
            String toName,
            String toPhone,
            String toAddress,
            BigDecimal subtotal,
            BigDecimal shippingFee,
            BigDecimal discountAmount,
            BigDecimal totalAmount,
            BigDecimal codAmount,
            String paymentSummary,
            String note,
            int weightGrams,
            int lengthCm,
            int widthCm,
            int heightCm,
            List<OrderItem> items) {
    }

    /**
     * Sinh ma van don 7 ky tu (L9 + 5 ky tu chu hoa/so, bo O/0/I/1) tat dinh theo huong van chuyen va ID.
     */
    public static String generateFallbackTrackingCode(String direction, UUID id) {
        String seed = (direction == null ? "ORDER" : direction) + ":" + (id == null ? UUID.randomUUID() : id);
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(seed.getBytes(StandardCharsets.UTF_8));
            StringBuilder code = new StringBuilder("L9");
            for (int i = 0; i < 5; i++) {
                int idx = Byte.toUnsignedInt(hash[i]) % SAFE_ALPHABET.length();
                code.append(SAFE_ALPHABET.charAt(idx));
            }
            return code.toString();
        } catch (Exception ex) {
            throw new IllegalStateException("Khong the sinh ma van don du phong.", ex);
        }
    }

    public static boolean isFallbackTrackingCode(String trackingCode) {
        if (!StringUtils.hasText(trackingCode)) {
            return false;
        }
        String trimmed = trackingCode.trim();
        return trimmed.startsWith("LOCAL-") || FALLBACK_CODE_PATTERN.matcher(trimmed).matches();
    }

    public static String signToken(String secret, String scope, UUID id, String trackingCode) {
        String key = StringUtils.hasText(secret) ? secret : "rehome-waybill-secret";
        String data = scope + ":" + id + ":" + (trackingCode == null ? "" : trackingCode.trim());
        try {
            Mac mac = Mac.getInstance(HMAC_ALG);
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), HMAC_ALG));
            byte[] raw = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(32);
            for (int i = 0; i < 16 && i < raw.length; i++) {
                hex.append(String.format("%02x", raw[i]));
            }
            return hex.toString();
        } catch (Exception ex) {
            throw new IllegalStateException("Khong the ky token in phieu van don.", ex);
        }
    }

    public static boolean verifyToken(
            String secret, String scope, UUID id, String trackingCode, String providedToken) {
        if (id == null || !StringUtils.hasText(trackingCode) || !StringUtils.hasText(providedToken)) {
            return false;
        }
        String expected = signToken(secret, scope, id, trackingCode);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                providedToken.trim().getBytes(StandardCharsets.UTF_8));
    }

    public static String buildOrderPrintUrl(UUID orderId, String trackingCode, String printPath, String secret) {
        String token = signToken(secret, SCOPE_ORDER, orderId, trackingCode);
        String safePath = StringUtils.hasText(printPath) ? printPath : "printA5";
        if (RequestContextHolder.getRequestAttributes() != null) {
            return ServletUriComponentsBuilder.fromCurrentContextPath()
                    .path("/demo/ghn-simulator/orders/{id}/{printPath}")
                    .queryParam("token", token)
                    .buildAndExpand(orderId, safePath)
                    .toUriString();
        }
        return "http://localhost:8080/demo/ghn-simulator/orders/" + orderId + "/" + safePath + "?token=" + token;
    }

    public static String buildReturnPrintUrl(
            UUID returnRequestId, boolean reshipment, String trackingCode, String printPath, String secret) {
        String scope = reshipment ? SCOPE_RETURN_SHIP_BACK : SCOPE_RETURN_PICKUP;
        String directionSegment = reshipment ? "ship-back" : "pickup";
        String token = signToken(secret, scope, returnRequestId, trackingCode);
        String safePath = StringUtils.hasText(printPath) ? printPath : "printA5";
        if (RequestContextHolder.getRequestAttributes() != null) {
            return ServletUriComponentsBuilder.fromCurrentContextPath()
                    .path("/demo/ghn-simulator/returns/{id}/{direction}/{printPath}")
                    .queryParam("token", token)
                    .buildAndExpand(returnRequestId, directionSegment, safePath)
                    .toUriString();
        }
        return "http://localhost:8080/demo/ghn-simulator/returns/" + returnRequestId
                + "/" + directionSegment + "/" + safePath + "?token=" + token;
    }

    public static WaybillData fromOrder(Order order, List<OrderItem> items) {
        return fromOrder(order, items, 500, 30, 20, 10);
    }

    public static WaybillData fromOrder(
            Order order, List<OrderItem> items, int weightGrams, int lengthCm, int widthCm, int heightCm) {
        Warehouse warehouse = order.getWarehouse();
        return new WaybillData(
                order.getGhnTrackingCode(),
                order.getOrderNo(),
                order.getShipmentCreatedAt() != null ? order.getShipmentCreatedAt() : Instant.now(),
                order.getExpectedDeliveryDate(),
                warehouse != null ? warehouse.getName() : "Điểm ký gửi ReHome",
                warehouse != null ? warehouse.getPhone() : "",
                warehouse != null
                        ? joinAddress(warehouse.getAddress(), warehouse.getWardName(), warehouse.getProvinceName())
                        : "",
                order.getShippingRecipientName(),
                order.getShippingPhone(),
                joinAddress(order.getShippingAddressDetail(), order.getShippingWardName(), order.getShippingProvinceName()),
                order.getSubtotal(),
                order.getShippingFee(),
                order.getDiscountAmount(),
                order.getTotalAmount(),
                BigDecimal.ZERO,
                formatOrderPayment(order.getPaymentMethod()),
                order.getBuyerNote(),
                weightGrams,
                lengthCm,
                widthCm,
                heightCm,
                items
        );
    }

    public static WaybillData fromReturnPickup(ReturnRequest returnRequest, List<OrderItem> items) {
        return fromReturnPickup(returnRequest, items, 500, 30, 20, 10);
    }

    public static WaybillData fromReturnPickup(
            ReturnRequest returnRequest, List<OrderItem> items,
            int weightGrams, int lengthCm, int widthCm, int heightCm) {
        Order order = returnRequest.getOrder();
        Warehouse warehouse = order.getWarehouse();
        return new WaybillData(
                returnRequest.getGhnReturnTrackingCode(),
                order.getOrderNo(),
                returnRequest.getCreatedAt() != null ? returnRequest.getCreatedAt() : Instant.now(),
                null,
                order.getShippingRecipientName(),
                order.getShippingPhone(),
                joinAddress(order.getShippingAddressDetail(), order.getShippingWardName(), order.getShippingProvinceName()),
                warehouse != null ? warehouse.getName() : "Điểm ký gửi ReHome",
                warehouse != null ? warehouse.getPhone() : "",
                warehouse != null
                        ? joinAddress(warehouse.getAddress(), warehouse.getWardName(), warehouse.getProvinceName())
                        : "",
                order.getSubtotal(),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                order.getSubtotal(),
                BigDecimal.ZERO,
                "Thu hồi hàng trả (Người gửi trả cước)",
                returnRequest.getReason(),
                weightGrams,
                lengthCm,
                widthCm,
                heightCm,
                items
        );
    }

    public static WaybillData fromReturnShipBack(
            ReturnRequest returnRequest, List<OrderItem> items, ShippingAddress resolvedShipBackAddress) {
        return fromReturnShipBack(returnRequest, items, resolvedShipBackAddress, 500, 30, 20, 10);
    }

    public static WaybillData fromReturnShipBack(
            ReturnRequest returnRequest, List<OrderItem> items, ShippingAddress resolvedShipBackAddress,
            int weightGrams, int lengthCm, int widthCm, int heightCm) {
        Order order = returnRequest.getOrder();
        Warehouse warehouse = order.getWarehouse();
        String toName = firstText(returnRequest.getShipBackRecipientName(),
                resolvedShipBackAddress != null ? resolvedShipBackAddress.getRecipientName() : null,
                order.getShippingRecipientName());
        String toPhone = firstText(returnRequest.getShipBackPhone(),
                resolvedShipBackAddress != null ? resolvedShipBackAddress.getPhone() : null,
                order.getShippingPhone());
        String toDetail = firstText(returnRequest.getShipBackAddressDetail(),
                resolvedShipBackAddress != null ? resolvedShipBackAddress.getAddressDetail() : null,
                order.getShippingAddressDetail());
        String toWard = firstText(returnRequest.getShipBackWardName(),
                resolvedShipBackAddress != null ? resolvedShipBackAddress.getWardName() : null,
                order.getShippingWardName());
        String toProvince = firstText(returnRequest.getShipBackProvinceName(),
                resolvedShipBackAddress != null ? resolvedShipBackAddress.getProvinceName() : null,
                order.getShippingProvinceName());
        BigDecimal shipBackFee = returnRequest.getShipBackFee() != null ? returnRequest.getShipBackFee() : BigDecimal.ZERO;
        return new WaybillData(
                returnRequest.getShipBackTrackingCode(),
                order.getOrderNo(),
                returnRequest.getShipBackShippedAt() != null ? returnRequest.getShipBackShippedAt() : Instant.now(),
                null,
                warehouse != null ? warehouse.getName() : "Điểm ký gửi ReHome",
                warehouse != null ? warehouse.getPhone() : "",
                warehouse != null
                        ? joinAddress(warehouse.getAddress(), warehouse.getWardName(), warehouse.getProvinceName())
                        : "",
                toName,
                toPhone,
                joinAddress(toDetail, toWard, toProvince),
                order.getSubtotal(),
                shipBackFee,
                BigDecimal.ZERO,
                shipBackFee,
                BigDecimal.ZERO,
                formatShipBackPayment(returnRequest.getShipBackPaymentMethod()),
                "Gửi lại hàng trả - Đơn " + (order.getOrderNo() == null ? "" : order.getOrderNo()),
                weightGrams,
                lengthCm,
                widthCm,
                heightCm,
                items
        );
    }

    public static String renderWaybillHtml(WaybillData data, String printPath) {
        String trackingCode = safe(data.trackingCode());
        String orderNo = safe(data.orderNo());
        String createdTime = formatTime(data.createdAt() != null ? data.createdAt() : Instant.now());

        StringBuilder itemLines = new StringBuilder();
        int totalQty = 0;
        if (data.items() != null) {
            for (OrderItem item : data.items()) {
                totalQty += 1;
                String sku = item.getProduct() != null ? safe(item.getProduct().getId()) : "";
                String name = item.getProduct() != null ? safe(item.getProduct().getName()) : "Sản phẩm";
                String size = item.getProduct() != null && StringUtils.hasText(item.getProduct().getSize())
                        ? " (Size " + safe(item.getProduct().getSize()) + ")" : "";
                String price = item.getPriceAtOrder() != null ? " · " + formatVnd(item.getPriceAtOrder()) : "";
                itemLines.append("<div class=\"item-line\">- <strong>").append(name).append("</strong>")
                        .append(size)
                        .append(sku.isEmpty() ? "" : " [" + sku + "]")
                        .append(" · SL: 1")
                        .append(price)
                        .append("</div>");
            }
        }
        if (itemLines.isEmpty()) {
            itemLines.append("<div class=\"item-line\">- Sản phẩm đơn hàng, SL: 1</div>");
            totalQty = 1;
        }

        StringBuilder metaLines = new StringBuilder();
        metaLines.append("<div><strong>Ngày tạo:</strong> ").append(safe(createdTime)).append("</div>");
        if (data.expectedDeliveryAt() != null) {
            metaLines.append("<div><strong>Dự kiến giao:</strong> ")
                    .append(safe(DATE_FMT.format(data.expectedDeliveryAt().atZone(VN_ZONE))))
                    .append("</div>");
        }
        if (data.subtotal() != null) {
            metaLines.append("<div><strong>Tiền hàng:</strong> ").append(formatVnd(data.subtotal())).append("</div>");
        }
        if (data.shippingFee() != null && data.shippingFee().compareTo(BigDecimal.ZERO) > 0) {
            metaLines.append("<div><strong>Phí vận chuyển:</strong> ").append(formatVnd(data.shippingFee())).append("</div>");
        }
        if (data.discountAmount() != null && data.discountAmount().compareTo(BigDecimal.ZERO) > 0) {
            metaLines.append("<div><strong>Giảm giá:</strong> -").append(formatVnd(data.discountAmount())).append("</div>");
        }
        if (data.totalAmount() != null) {
            metaLines.append("<div><strong>Tổng giá trị đơn:</strong> <strong>")
                    .append(formatVnd(data.totalAmount())).append("</strong></div>");
        }
        if (StringUtils.hasText(data.paymentSummary())) {
            metaLines.append("<div><strong>Thanh toán:</strong> ").append(safe(data.paymentSummary())).append("</div>");
        }
        if (StringUtils.hasText(data.note())) {
            metaLines.append("<div><strong>Ghi chú:</strong> ").append(safe(data.note())).append("</div>");
        }

        String pageSizeCss = switch (printPath == null ? "printA5" : printPath) {
            case "print80x80" -> "80mm 80mm";
            case "print52x70" -> "52mm 70mm";
            default -> "A5 landscape";
        };
        String sizeLabel = switch (printPath == null ? "printA5" : printPath) {
            case "print80x80" -> "80×80";
            case "print52x70" -> "52×70";
            default -> "A5";
        };

        String ghnLogoTag = StringUtils.hasText(GHN_LOGO_DATA_URI)
                ? "<img class=\"ghn-logo\" src=\"" + GHN_LOGO_DATA_URI + "\" alt=\"GHN Express\" />"
                : "<div class=\"brand-fallback\"><span>GHN</span> Express</div>";

        String barcodeSvg = buildBarcodeSvg(data.trackingCode());
        String codText = formatPlainNumber(data.codAmount() != null ? data.codAmount() : BigDecimal.ZERO) + " VND";
        int weightGrams = data.weightGrams() > 0 ? data.weightGrams() : 500;
        String dimensionsText = (data.lengthCm() > 0 && data.widthCm() > 0 && data.heightCm() > 0)
                ? " · Kích thước: " + data.lengthCm() + "×" + data.widthCm() + "×" + data.heightCm() + " cm"
                : "";

        return """
                <!DOCTYPE html>
                <html lang="vi">
                <head>
                  <meta charset="UTF-8">
                  <meta name="viewport" content="width=device-width, initial-scale=1.0">
                  <title>Phiếu vận đơn %s - GHN Express</title>
                  <style>
                    @page { size: %s; margin: 6mm; }
                    * { box-sizing: border-box; }
                    body {
                      font-family: Arial, Helvetica, "Segoe UI", sans-serif;
                      color: #000; background: #eef1f5; margin: 0; padding: 18px;
                    }
                    .toolbar {
                      max-width: 780px; margin: 0 auto 12px; display: flex; justify-content: space-between;
                      align-items: center; gap: 8px;
                    }
                    .toolbar-note { color: #4b5563; font-size: 13px; }
                    .toolbar button {
                      background: #f26522; color: #fff; border: 0; border-radius: 6px; padding: 8px 18px;
                      font-size: 14px; font-weight: 700; cursor: pointer;
                    }
                    .sheet {
                      max-width: 780px; margin: 0 auto; background: #fff;
                      border: 1.8px solid #111; padding: 0;
                    }
                    .row-header {
                      display: grid; grid-template-columns: 44%% 56%%;
                      border-bottom: 1.5px dashed #333; padding: 14px 16px 12px; align-items: center;
                    }
                    .logo-col {
                      display: flex; align-items: center; justify-content: flex-start;
                    }
                    .ghn-logo { height: 78px; width: auto; max-width: 100%%; object-fit: contain; display: block; }
                    .brand-fallback { font-size: 28px; font-weight: 900; color: #00467f; }
                    .brand-fallback span { color: #f26522; }
                    .barcode-col { text-align: center; padding-left: 10px; }
                    .barcode-col svg { width: 100%%; max-width: 380px; height: 64px; display: block; margin: 0 auto; }
                    .tracking-code {
                      font-size: 15px; font-weight: 700; letter-spacing: 1.5px; margin-top: 3px;
                    }
                    .order-id {
                      font-size: 14px; margin-top: 4px; text-align: left; padding-left: 18px;
                    }
                    .row-addr {
                      display: grid; grid-template-columns: 50%% 50%%;
                      border-bottom: 1.5px dashed #333;
                    }
                    .addr-col { padding: 10px 14px; font-size: 14px; line-height: 1.45; }
                    .addr-col + .addr-col { border-left: 1.2px solid #333; padding-left: 16px; }
                    .row-items {
                      display: grid; grid-template-columns: 50%% 50%%;
                      border-bottom: 1.5px dashed #333; min-height: 88px;
                    }
                    .meta-col {
                      padding: 10px 14px; font-size: 13px; line-height: 1.5;
                      border-right: 1.2px solid #333;
                    }
                    .items-col { padding: 10px 16px; font-size: 13.5px; line-height: 1.5; }
                    .item-line { padding-left: 6px; margin-top: 2px; }
                    .row-footer {
                      display: grid; grid-template-columns: 50%% 50%%; padding: 12px 14px 16px;
                      align-items: start;
                    }
                    .cod-col { padding-right: 12px; }
                    .cod-row {
                      display: flex; align-items: baseline; gap: 12px; margin-bottom: 10px;
                      font-size: 14px;
                    }
                    .cod-amount { font-size: 26px; font-weight: 800; letter-spacing: 0.5px; }
                    .notes { font-size: 13.5px; line-height: 1.55; margin: 0; padding: 0; list-style: none; }
                    .sign-col { padding-left: 16px; }
                    .weight-line { font-size: 13.5px; margin-bottom: 10px; }
                    .sign-box {
                      border: 1.5px solid #111; min-height: 104px; padding: 10px 12px; text-align: center;
                    }
                    .sign-title { font-size: 18px; font-weight: 800; margin-bottom: 4px; }
                    .sign-sub { font-size: 13.5px; line-height: 1.35; }
                    @media print {
                      body { background: #fff; padding: 0; }
                      .toolbar { display: none; }
                      .sheet { max-width: none; width: 100%%; }
                    }
                  </style>
                </head>
                <body>
                  <div class="toolbar">
                    <span class="toolbar-note">Phiếu gửi hàng GHN Express · Khổ %s</span>
                    <button type="button" onclick="window.print()">In phiếu %s</button>
                  </div>
                  <div class="sheet">
                    <div class="row-header">
                      <div class="logo-col">
                        %s
                      </div>
                      <div class="barcode-col">
                        %s
                        <div class="tracking-code">%s</div>
                        <div class="order-id">ID đơn hàng: <strong>%s</strong></div>
                      </div>
                    </div>

                    <div class="row-addr">
                      <div class="addr-col">
                        <div><strong>Từ: %s · %s</strong></div>
                        <div>%s</div>
                      </div>
                      <div class="addr-col">
                        <div><strong>Đến: %s · %s</strong></div>
                        <div>%s</div>
                      </div>
                    </div>

                    <div class="row-items">
                      <div class="meta-col">
                        %s
                      </div>
                      <div class="items-col">
                        <div><strong>Hàng hóa (Tổng SL: %d)</strong></div>
                        %s
                      </div>
                    </div>

                    <div class="row-footer">
                      <div class="cod-col">
                        <div class="cod-row">
                          <span>Tiền thu người nhận:</span>
                          <span class="cod-amount">%s</span>
                        </div>
                        <ul class="notes">
                          <li>- Cho xem, không thử hàng,</li>
                          <li>- Chuyển hoàn sau 3 lần phát</li>
                          <li>- Lưu kho tối đa 5 ngày</li>
                        </ul>
                      </div>
                      <div class="sign-col">
                        <div class="weight-line">Khối lượng: %d gram%s</div>
                        <div class="sign-box">
                          <div class="sign-title">Chữ ký người nhận</div>
                          <div class="sign-sub">Xác nhận hàng nguyên vẹn, không bị móp/vỡ</div>
                        </div>
                      </div>
                    </div>
                  </div>
                </body>
                </html>
                """.formatted(
                trackingCode,
                pageSizeCss,
                sizeLabel,
                sizeLabel,
                ghnLogoTag,
                barcodeSvg,
                trackingCode,
                orderNo,
                safe(data.fromName()),
                safe(data.fromPhone()),
                safe(data.fromAddress()),
                safe(data.toName()),
                safe(data.toPhone()),
                safe(data.toAddress()),
                metaLines.toString(),
                totalQty,
                itemLines.toString(),
                safe(codText),
                weightGrams,
                safe(dimensionsText)
        );
    }

    private static String formatOrderPayment(OrderPaymentMethod method) {
        if (method == null) {
            return "Đã thanh toán trước";
        }
        return switch (method) {
            case WALLET -> "Đã thanh toán (Ví ReHome)";
            case VNPAY -> "Đã thanh toán (VNPay)";
        };
    }

    private static String formatShipBackPayment(ShipBackPaymentMethod method) {
        if (method == null) {
            return "Đã thanh toán phí gửi lại";
        }
        return switch (method) {
            case WALLET -> "Đã thanh toán phí gửi lại (Ví ReHome)";
            case VNPAY -> "Đã thanh toán phí gửi lại (VNPay)";
            case GHN_RECIPIENT -> "Người nhận trả cước";
        };
    }

    private static String formatPlainNumber(BigDecimal amount) {
        if (amount == null) {
            return "0";
        }
        NumberFormat nf = NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN"));
        nf.setMaximumFractionDigits(0);
        return nf.format(amount);
    }

    private static String loadDataUri(String resourcePath, String mimeType) {
        try (InputStream in = GhnWaybillSupport.class.getResourceAsStream(resourcePath)) {
            if (in == null) {
                return "";
            }
            byte[] bytes = in.readAllBytes();
            return "data:" + mimeType + ";base64," + Base64.getEncoder().encodeToString(bytes);
        } catch (Exception ex) {
            return "";
        }
    }

    private static String buildBarcodeSvg(String code) {
        String value = StringUtils.hasText(code) ? code.trim() : "GHN";
        StringBuilder bars = new StringBuilder();
        int x = 10;
        bars.append("<rect x=\"").append(x).append("\" y=\"0\" width=\"2\" height=\"46\" fill=\"#111\"/>");
        x += 4;
        bars.append("<rect x=\"").append(x).append("\" y=\"0\" width=\"1\" height=\"46\" fill=\"#111\"/>");
        x += 3;
        for (int i = 0; i < value.length(); i++) {
            int ch = value.charAt(i);
            for (int bit = 0; bit < 6; bit++) {
                int w = ((ch >> bit) & 1) == 1 ? 3 : 1;
                if (bit % 2 == 0) {
                    bars.append("<rect x=\"").append(x).append("\" y=\"0\" width=\"")
                            .append(w).append("\" height=\"46\" fill=\"#111\"/>");
                }
                x += w + 1;
            }
        }
        bars.append("<rect x=\"").append(x).append("\" y=\"0\" width=\"2\" height=\"46\" fill=\"#111\"/>");
        x += 12;
        return "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 " + x
                + " 46\" style=\"max-width: 100%; height: 48px\" aria-label=\"Barcode\">"
                + bars + "</svg>";
    }

    private static String firstText(String... values) {
        for (String v : values) {
            if (StringUtils.hasText(v)) {
                return v.trim();
            }
        }
        return "";
    }

    private static String joinAddress(String detail, String ward, String province) {
        List<String> parts = new ArrayList<>();
        addPart(parts, detail);
        addPart(parts, ward);
        addPart(parts, province);
        return String.join(", ", parts);
    }

    private static void addPart(List<String> parts, String value) {
        if (!StringUtils.hasText(value)) {
            return;
        }
        String trimmed = value.trim();
        if (parts.stream().noneMatch(p -> p.toLowerCase(Locale.ROOT).contains(trimmed.toLowerCase(Locale.ROOT)))) {
            parts.add(trimmed);
        }
    }

    private static String formatVnd(BigDecimal amount) {
        if (amount == null) {
            return "0 đ";
        }
        NumberFormat nf = NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN"));
        nf.setMaximumFractionDigits(0);
        return nf.format(amount) + " đ";
    }

    private static String formatTime(Instant instant) {
        return TIME_FMT.format(instant.atZone(VN_ZONE));
    }

    private static String safe(String value) {
        return value == null ? "" : HtmlUtils.htmlEscape(value.trim(), "UTF-8");
    }
}
