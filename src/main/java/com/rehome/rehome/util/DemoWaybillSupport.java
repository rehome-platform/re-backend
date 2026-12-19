package com.rehome.rehome.util;

import com.rehome.rehome.entity.marketplace.Order;
import com.rehome.rehome.entity.marketplace.OrderItem;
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

/**
 * Ky token HMAC va dung phieu van don A5 du phong khi bat che do demo ({@code app.demo.ghn-simulator-enabled=true})
 * va GHN Sandbox gian doan.
 */
public final class DemoWaybillSupport {

    private static final String HMAC_ALG = "HmacSHA256";
    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private DemoWaybillSupport() {
    }

    public static String signToken(String secret, UUID orderId, String trackingCode) {
        String key = StringUtils.hasText(secret) ? secret : "rehome-demo-waybill";
        String data = "waybill:" + orderId + ":" + (trackingCode == null ? "" : trackingCode.trim());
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
            throw new IllegalStateException("Khong the ky token phieu van don demo.", ex);
        }
    }

    public static boolean verifyToken(String secret, UUID orderId, String trackingCode, String providedToken) {
        if (orderId == null || !StringUtils.hasText(trackingCode) || !StringUtils.hasText(providedToken)) {
            return false;
        }
        String expected = signToken(secret, orderId, trackingCode);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                providedToken.trim().getBytes(StandardCharsets.UTF_8));
    }

    public static String buildPrintUrl(UUID orderId, String trackingCode, String printPath, String secret) {
        String token = signToken(secret, orderId, trackingCode);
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

    public static String renderOrderWaybillHtml(Order order, List<OrderItem> items, String printPath) {
        Warehouse warehouse = order.getWarehouse();
        String trackingCode = safe(order.getGhnTrackingCode());
        String orderNo = safe(order.getOrderNo());
        String createdTime = formatTime(order.getShipmentCreatedAt() != null
                ? order.getShipmentCreatedAt() : Instant.now());

        String fromName = warehouse != null ? safe(warehouse.getName()) : "Điểm ký gửi ReHome";
        String fromPhone = warehouse != null ? safe(warehouse.getPhone()) : "";
        String fromAddr = warehouse != null
                ? joinAddress(warehouse.getAddress(), warehouse.getWardName(), warehouse.getProvinceName())
                : "";

        String toName = safe(order.getShippingRecipientName());
        String toPhone = safe(order.getShippingPhone());
        String toAddr = joinAddress(order.getShippingAddressDetail(),
                order.getShippingWardName(), order.getShippingProvinceName());

        StringBuilder itemRows = new StringBuilder();
        int idx = 1;
        if (items != null) {
            for (OrderItem item : items) {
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

        String barcodeSvg = buildBarcodeSvg(order.getGhnTrackingCode());

        return """
                <!DOCTYPE html>
                <html lang="vi">
                <head>
                  <meta charset="UTF-8">
                  <meta name="viewport" content="width=device-width, initial-scale=1.0">
                  <title>Phiếu vận đơn %s - ReHome</title>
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
                      background: #f97316; color: #fff; border: 0; border-radius: 8px; padding: 8px 16px;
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
                    .brand span { color: #f97316; }
                    .badge {
                      font-size: 11px; font-weight: 700; padding: 3px 8px; border-radius: 4px;
                      background: #fff7ed; color: #c2410c; border: 1px solid #fdba74;
                    }
                    .barcode-box {
                      text-align: center; border-bottom: 1px dashed #6b7280; padding: 8px 0 10px; margin-bottom: 10px;
                    }
                    .tracking-code {
                      font-size: 20px; font-weight: 800; letter-spacing: 2px; margin-top: 4px;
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
                    <span class="muted">Khổ in: A5 · Phiếu vận đơn dự phòng (GHN Sandbox)</span>
                    <button type="button" onclick="window.print()">In phiếu A5</button>
                  </div>
                  <div class="sheet">
                    <div class="header">
                      <div>
                        <div class="brand"><span>GHN</span> EXPRESS · ReHome</div>
                        <div class="muted">Mã đơn hàng: <strong>%s</strong> · %s</div>
                      </div>
                      <div class="badge">DEMO / SANDBOX</div>
                    </div>

                    <div class="barcode-box">
                      %s
                      <div class="tracking-code">%s</div>
                    </div>

                    <div class="grid">
                      <div class="box">
                        <div class="box-title">Từ (Kho gửi)</div>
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
                        <div class="muted">Đã thanh toán trước trên ReHome</div>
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
                orderNo,
                safe(createdTime),
                barcodeSvg,
                trackingCode,
                fromName,
                fromPhone,
                safe(fromAddr),
                toName,
                toPhone,
                safe(toAddr),
                itemRows.toString()
        );
    }

    private static String buildBarcodeSvg(String code) {
        String value = StringUtils.hasText(code) ? code.trim() : "LOCAL-DEMO";
        StringBuilder bars = new StringBuilder();
        int x = 10;
        // Start guard bars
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
        // End guard bars
        bars.append("<rect x=\"").append(x).append("\" y=\"0\" width=\"2\" height=\"46\" fill=\"#111\"/>");
        x += 12;
        return "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 " + x
                + " 46\" style=\"max-width: 100%; height: 48px\" aria-label=\"Barcode\">"
                + bars + "</svg>";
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
