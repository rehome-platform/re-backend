package com.rehome.rehome.util;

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
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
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

    public static final String SCOPE_ORDER = "order";
    public static final String SCOPE_RETURN_PICKUP = "return-pickup";
    public static final String SCOPE_RETURN_SHIP_BACK = "return-ship-back";

    private GhnWaybillSupport() {
    }

    public record WaybillData(
            String trackingCode,
            String orderNo,
            Instant createdAt,
            String fromName,
            String fromPhone,
            String fromAddress,
            String toName,
            String toPhone,
            String toAddress,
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
        Warehouse warehouse = order.getWarehouse();
        return new WaybillData(
                order.getGhnTrackingCode(),
                order.getOrderNo(),
                order.getShipmentCreatedAt() != null ? order.getShipmentCreatedAt() : Instant.now(),
                warehouse != null ? warehouse.getName() : "Điểm ký gửi ReHome",
                warehouse != null ? warehouse.getPhone() : "",
                warehouse != null
                        ? joinAddress(warehouse.getAddress(), warehouse.getWardName(), warehouse.getProvinceName())
                        : "",
                order.getShippingRecipientName(),
                order.getShippingPhone(),
                joinAddress(order.getShippingAddressDetail(), order.getShippingWardName(), order.getShippingProvinceName()),
                items
        );
    }

    public static WaybillData fromReturnPickup(ReturnRequest returnRequest, List<OrderItem> items) {
        Order order = returnRequest.getOrder();
        Warehouse warehouse = order.getWarehouse();
        return new WaybillData(
                returnRequest.getGhnReturnTrackingCode(),
                order.getOrderNo(),
                returnRequest.getCreatedAt() != null ? returnRequest.getCreatedAt() : Instant.now(),
                order.getShippingRecipientName(),
                order.getShippingPhone(),
                joinAddress(order.getShippingAddressDetail(), order.getShippingWardName(), order.getShippingProvinceName()),
                warehouse != null ? warehouse.getName() : "Điểm ký gửi ReHome",
                warehouse != null ? warehouse.getPhone() : "",
                warehouse != null
                        ? joinAddress(warehouse.getAddress(), warehouse.getWardName(), warehouse.getProvinceName())
                        : "",
                items
        );
    }

    public static WaybillData fromReturnShipBack(
            ReturnRequest returnRequest, List<OrderItem> items, ShippingAddress resolvedShipBackAddress) {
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
        return new WaybillData(
                returnRequest.getShipBackTrackingCode(),
                order.getOrderNo(),
                returnRequest.getShipBackShippedAt() != null ? returnRequest.getShipBackShippedAt() : Instant.now(),
                warehouse != null ? warehouse.getName() : "Điểm ký gửi ReHome",
                warehouse != null ? warehouse.getPhone() : "",
                warehouse != null
                        ? joinAddress(warehouse.getAddress(), warehouse.getWardName(), warehouse.getProvinceName())
                        : "",
                toName,
                toPhone,
                joinAddress(toDetail, toWard, toProvince),
                items
        );
    }

    public static String renderWaybillHtml(WaybillData data, String printPath) {
        String trackingCode = safe(data.trackingCode());
        String orderNo = safe(data.orderNo());
        String createdTime = formatTime(data.createdAt() != null ? data.createdAt() : Instant.now());

        StringBuilder itemRows = new StringBuilder();
        int idx = 1;
        if (data.items() != null) {
            for (OrderItem item : data.items()) {
                String sku = item.getProduct() != null ? safe(item.getProduct().getId()) : "";
                String name = item.getProduct() != null ? safe(item.getProduct().getName()) : "Sản phẩm";
                itemRows.append("<tr>")
                        .append("<td class=\"c\">").append(idx++).append("</td>")
                        .append("<td><strong>").append(name).append("</strong>")
                        .append(sku.isEmpty() ? "" : "<div class=\"muted\">SKU: " + sku + "</div>")
                        .append("</td>")
                        .append("<td class=\"c\">1</td>")
                        .append("<td class=\"r\">").append(formatVnd(item.getPriceAtOrder())).append("</td>")
                        .append("</tr>");
            }
        }
        if (itemRows.isEmpty()) {
            itemRows.append("<tr><td colspan=\"4\" class=\"c muted\">Không có sản phẩm</td></tr>");
        }

        String pageSizeCss = switch (printPath == null ? "printA5" : printPath) {
            case "print80x80" -> "80mm 80mm";
            case "print52x70" -> "52mm 70mm";
            default -> "A5 portrait";
        };
        String sizeLabel = switch (printPath == null ? "printA5" : printPath) {
            case "print80x80" -> "80×80";
            case "print52x70" -> "52×70";
            default -> "A5";
        };

        String barcodeSvg = buildBarcodeSvg(data.trackingCode());

        return """
                <!DOCTYPE html>
                <html lang="vi">
                <head>
                  <meta charset="UTF-8">
                  <meta name="viewport" content="width=device-width, initial-scale=1.0">
                  <title>Phiếu vận đơn %s - GHN Express</title>
                  <style>
                    @page { size: %s; margin: 8mm; }
                    * { box-sizing: border-box; }
                    body {
                      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Arial, sans-serif;
                      color: #111827; background: #f3f4f6; margin: 0; padding: 16px;
                    }
                    .toolbar {
                      max-width: 148mm; margin: 0 auto 12px; display: flex; justify-content: space-between;
                      align-items: center; gap: 8px;
                    }
                    .toolbar button {
                      background: #f26522; color: #fff; border: 0; border-radius: 8px; padding: 8px 16px;
                      font-size: 14px; font-weight: 600; cursor: pointer;
                    }
                    .sheet {
                      max-width: 148mm; margin: 0 auto; background: #fff; border: 2px solid #111827;
                      padding: 14px; border-radius: 4px;
                    }
                    .header {
                      display: flex; justify-content: space-between; align-items: center;
                      border-bottom: 2px solid #111827; padding-bottom: 10px; margin-bottom: 10px;
                    }
                    .brand { font-size: 20px; font-weight: 800; letter-spacing: 0.5px; }
                    .brand span { color: #f26522; }
                    .service-tag {
                      font-size: 11px; font-weight: 700; padding: 3px 8px; border-radius: 4px;
                      background: #111827; color: #fff; letter-spacing: 0.5px;
                    }
                    .barcode-box {
                      text-align: center; border-bottom: 1px dashed #6b7280; padding: 8px 0 10px; margin-bottom: 10px;
                    }
                    .tracking-code {
                      font-size: 22px; font-weight: 800; letter-spacing: 3px; margin-top: 4px;
                    }
                    .grid {
                      display: grid; grid-template-columns: 1fr 1fr; gap: 10px;
                      border-bottom: 1px dashed #6b7280; padding-bottom: 10px; margin-bottom: 10px;
                    }
                    .box { font-size: 12px; line-height: 1.45; }
                    .box-title {
                      font-size: 11px; text-transform: uppercase; font-weight: 700; color: #4b5563; margin-bottom: 4px;
                    }
                    .meta {
                      display: flex; justify-content: space-between; font-size: 12px;
                      border-bottom: 1px solid #e5e7eb; padding-bottom: 8px; margin-bottom: 10px;
                    }
                    table { width: 100%%; border-collapse: collapse; font-size: 12px; margin-bottom: 12px; }
                    th, td { border: 1px solid #d1d5db; padding: 5px 6px; text-align: left; vertical-align: top; }
                    th { background: #f9fafb; font-weight: 700; }
                    .c { text-align: center; }
                    .r { text-align: right; white-space: nowrap; }
                    .muted { color: #6b7280; font-size: 11px; }
                    .footer {
                      display: grid; grid-template-columns: 1fr 1fr; gap: 10px; border-top: 2px solid #111827;
                      padding-top: 10px; font-size: 12px;
                    }
                    .cod { font-size: 18px; font-weight: 800; color: #111827; }
                    .sign {
                      border: 1px dashed #9ca3af; min-height: 54px; padding: 6px; text-align: center;
                      font-size: 11px; color: #6b7280;
                    }
                    @media print {
                      body { background: #fff; padding: 0; }
                      .toolbar { display: none; }
                      .sheet { max-width: none; border-radius: 0; }
                    }
                  </style>
                </head>
                <body>
                  <div class="toolbar">
                    <span class="muted">Phiếu gửi hàng GHN · Khổ %s</span>
                    <button type="button" onclick="window.print()">In phiếu %s</button>
                  </div>
                  <div class="sheet">
                    <div class="header">
                      <div>
                        <div class="brand"><span>GHN</span> EXPRESS</div>
                        <div class="muted">Mã đơn hàng: <strong>%s</strong> · %s</div>
                      </div>
                      <div class="service-tag">CHUẨN</div>
                    </div>

                    <div class="barcode-box">
                      %s
                      <div class="tracking-code">%s</div>
                    </div>

                    <div class="grid">
                      <div class="box">
                        <div class="box-title">Từ (Người gửi)</div>
                        <div><strong>%s</strong></div>
                        <div>SĐT: %s</div>
                        <div>%s</div>
                      </div>
                      <div class="box">
                        <div class="box-title">Đến (Người nhận)</div>
                        <div><strong>%s</strong></div>
                        <div>SĐT: %s</div>
                        <div>%s</div>
                      </div>
                    </div>

                    <div class="meta">
                      <div><strong>Chỉ dẫn giao:</strong> Cho xem hàng, không cho thử</div>
                      <div><strong>Cước phí:</strong> Người gửi trả</div>
                    </div>

                    <table>
                      <thead>
                        <tr>
                          <th class="c" style="width: 28px">#</th>
                          <th>Nội dung hàng hóa</th>
                          <th class="c" style="width: 36px">SL</th>
                          <th class="r" style="width: 85px">Giá trị</th>
                        </tr>
                      </thead>
                      <tbody>
                        %s
                      </tbody>
                    </table>

                    <div class="footer">
                      <div>
                        <div class="box-title">Tiền thu hộ người nhận (COD)</div>
                        <div class="cod">0 đ</div>
                        <div class="muted">Không thu tiền người nhận</div>
                      </div>
                      <div class="sign">
                        Chữ ký người nhận<br><br>Xác nhận hàng nguyên vẹn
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
                orderNo,
                safe(createdTime),
                barcodeSvg,
                trackingCode,
                safe(data.fromName()),
                safe(data.fromPhone()),
                safe(data.fromAddress()),
                safe(data.toName()),
                safe(data.toPhone()),
                safe(data.toAddress()),
                itemRows.toString()
        );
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
