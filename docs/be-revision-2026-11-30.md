# Đối chiếu danh sách BE sửa đổi ngày 30/11/2026

Áp dụng trên code sau khi cập nhật develop và commit nền `84e9755`. Các mục đã có trong commit nền được kiểm tra lại và giữ nguyên. B10 đã được rút khỏi phạm vi.

| Mã | Kết quả trong code |
|---|---|
| B1 | Thêm đúng alias `GET /return-requests/{id}/ship-back/label?size=A5`, dùng vận đơn gửi lại đã lưu; kiểm tra Moderator cùng kho. |
| B2 | Giữ công việc PACKING khi đơn chuyển PACKED; chỉ gỡ lúc bàn giao GHN. Danh sách chung khôi phục việc PACKED chưa bàn giao do bản cũ đã gỡ. |
| B3 | Đọc xác nhận danh tính và hạn hiệu lực từ API tasks, lưu trên server, hiệu lực 15 phút. |
| B4 | Bổ sung toàn bộ field thương lượng vào sản phẩm ký gửi của Member; lịch sử chỉ có ở chi tiết. |
| B5 | Bổ sung kiểm tra kho ở detail, reject, inspect, resolve, mark-lost. Các nhánh thay đổi dữ liệu kiểm tra trước khi cập nhật hoặc chuyển tiền. |
| B6 | Kiểm tra kho cho cả bốn loại bàn giao: rút hàng, cuối kỳ, trả hàng không hợp lệ, hàng xuống cấp. |
| B7 | Confirm-transfer nhận organizationId, chỉ chấp nhận tổ chức VERIFIED và không bị khóa; lưu định danh và lấy tên từ DB. |
| B8 | Lưu color/description sản phẩm và quốc gia thương hiệu. Request thương hiệu nhận country/originCountry/countryOfOrigin; response giữ country và thêm originCountry. |
| B9 | Verify tổ chức nhận note (alias verificationNote), lưu và đọc lại trong dữ liệu xác minh riêng tư. |
| B10 | Không làm thêm, theo yêu cầu rút task. |
| B11 | Việt hóa lý do hết hạn thanh toán VNPay cho giao dịch mới và có script sửa các dòng cũ dùng đúng thông báo tiếng Anh. |
| B12 | Sửa đổi pháp lý Ánh Dương; thêm đủ giấy tờ và hai ảnh demo cho CLB; thêm 6 ca thương lượng và 5 ca gửi lại hàng. |
| B13 | Đã có trạng thái in tem trong DB, danh sách chưa in qua ngày và PDF A4 nhiều tem. |
| B14 | Bổ sung API ban-preview chỉ đọc cho ADMIN. |
| B15 | Lưu bỏ qua đề xuất khóa ở server; báo cáo mới hợp lệ mở lại đề xuất. |
| B16 | Chặn ETA GHN trước thời điểm tạo đơn/tạo vận đơn bằng cách trả null; sửa ETA cũ bất hợp lý qua script. Chưa tái hiện được sự cố sandbox ngày 27/11 để kết luận nguyên nhân từ GHN. |
| B17 | Bỏ URL localhost trong dữ liệu seed; đóng gói ảnh/giấy tờ demo trong JAR; response chuyển URL /files theo host BE hoặc cấu hình PUBLIC_FILE_BASE_URL. |

## B1: in nhãn gửi lại

`GET /return-requests/{id}/ship-back/label?size=A5` — MODERATOR cùng điểm ký gửi.

`result` có `id`, `ghnTrackingCode`, `size`, `printUrl`. FE mở `result.printUrl`. Route cũ `/reshipment-label` vẫn hoạt động. Khổ hỗ trợ: A5, 80x80, 52x70.

GET chỉ in vận đơn đã có. Tạo vận đơn bằng `POST /return-requests/{id}/reshipment`; dùng chung `shipBackTrackingCode` và trạng thái của develop. Từ đợt 2 (B21), người mua bắt buộc trả phí trước bằng Ví/VNPay; chưa PAID trả 409 RETURN_SHIP_BACK_NOT_PAID. GHN không thu phí lần hai. Không tạo vận đơn trùng. Mã `LOCAL-DEMO-*` trong seed không in nhãn thật được.

## B2: tìm lại đơn PACKED chưa bàn giao

`GET /queues?type=PACKING` — toàn bộ việc của kho Moderator, bao gồm PACKED chưa có `handedOverAt`.

`GET /queues?type=PACKING&mine=true` — việc đã do chính Moderator nhận; các đơn vừa tạo vận đơn vẫn giữ nguyên người nhận và tiếp tục xuất hiện.

Mỗi dòng có `type=PACKING`, `status=PACKING|PACKED`, `refId` là UUID đơn và `orderNo`. Với các đơn cũ đã bị xóa queue và mất người nhận, mở danh sách chung trước để phục hồi rồi nhận việc lại; không tự gán cho nhân viên khác. Bàn giao GHN mới gỡ queue.

## B3: khôi phục xác nhận danh tính sau F5

`GET /counter/members/{accountId}/tasks` — MODERATOR.

Đọc các field trong `result`:

```json
{
  "identityConfirmed": true,
  "identityConfirmedAt": "2026-11-30T02:00:00Z",
  "identityExpiresAt": "2026-11-30T02:15:00Z",
  "identityConfirmedBy": "moderator-uuid"
}
```

Xác nhận qua `POST /counter/members/{accountId}/confirm-identity`, sau đó tải lại tasks. `identityConfirmed` được tính theo thời gian BE; FE không lưu cờ xác nhận riêng trong trình duyệt.

## B4: dữ liệu thương lượng của Member

`GET /products/mine` và `GET /products/mine/{id}` — MEMBER sở hữu sản phẩm.

Mỗi sản phẩm có `endOfTermDecision` như trước. Bên trong giữ các field cũ và bổ sung:

```json
{
  "reConsignStatus": "COUNTER_OFFERED",
  "proposalDeadline": "2026-12-02T02:00:00Z",
  "counterRoundsUsed": 1,
  "maxCounterRounds": 2,
  "memberCounterPrice": 180000,
  "memberCounterNote": "Mong muốn ký gửi lại với giá này",
  "counteredAt": "2026-11-30T02:00:00Z",
  "moderatorResponse": null,
  "moderatorResponseNote": null,
  "respondedAt": null
}
```

`maxCounterRounds` đọc từ cấu hình `re_consign_max_counter_rounds` (mặc định 2). Chỉ API chi tiết thêm `negotiationHistory`, sắp xếp tăng dần theo createdAt:

```json
{
  "negotiationHistory": [
    {"actor":"MODERATOR","action":"PROPOSE","price":160000,"note":"Đề xuất giá mới","createdAt":"2026-11-30T01:00:00Z"},
    {"actor":"MEMBER","action":"COUNTER_OFFER","price":180000,"note":"Mong muốn ký gửi lại với giá này","createdAt":"2026-11-30T02:00:00Z"}
  ]
}
```

Danh sách không query hoặc trả lịch sử. Giữ nguyên enum moderatorResponse ACCEPT/REPROPOSE/KEEP và action COUNTER_OFFER.

## Các contract bổ sung

- B7: `POST /products/{id}/unclaimed/confirm-transfer`, body `{"organizationId":"uuid"}`; chọn tổ chức từ `GET /api/organizations`.
- B8: POST/PUT products nhận color, description; POST/PUT brands nhận originCountry hoặc country. Field mới nullable để giữ tương thích.
- B9: `POST /api/organizations/{id}/verify`, body tùy chọn `{"note":"Đã đối chiếu bản gốc"}`. Đọc lại verificationNote qua API verification; không đưa ghi chú lên hồ sơ public.
- B13: `GET /products/sku-labels/pending`, `POST /products/sku-labels` (PDF A4), `POST /products/sku-labels/printed`; body hai API POST là `{"productIds":["SKU-1","SKU-2"]}`. Download không tự đánh dấu đã in; FE xác nhận in xong mới gọi printed.
- B14: `GET /api/admin/accounts/{accountId}/ban-preview`; `result` gồm accountId, role, status, canBan, message, effects[]. Không khóa tài khoản hay thay đổi dữ liệu.
- B15: `GET /ban-suggestions/{accountId}` và `POST /ban-suggestions/{accountId}/dismiss`; trạng thái dismissed, dismissedAt, dismissedBy được lưu trên server.

## Seed và file trên server

`scripts/seed_demo_full.sql` là script RESET cho DB demo, có TRUNCATE. Không chạy trên DB thật để nâng cấp.

- Thương lượng: HCM-ASM-009101..009106 lần lượt AWAITING_PRICE, PROPOSED, COUNTER_OFFERED, CONFIRMED, DECLINED, EXPIRED; Member1 sở hữu.
- Gửi lại: OD-2026-009201..009205 lần lượt AWAITING_PAYMENT, PAID, SHIPPING, DELIVERED, FAILED; Member1 là người mua, Member2 ký gửi.
- Ảnh quần/áo mẫu ở `/files/seed/tryon/top.png`, `/files/seed/tryon/bottom.png`; ba ảnh thử đồ ở `/files/seed/try-on/...`. Các file có sẵn trong JAR, không phụ thuộc thư mục uploads của laptop, dùng được cả local storage và Cloudinary.
- Giấy tờ và CCCD chỉ là mẫu ghi rõ DEMO. Chúng vẫn đi qua các API legal-files có xác thực, không mở public thư mục giấy tờ.
- URL CDN thực không bị đổi. URL /files và localhost cũ được trả theo host request. Có thể cấu hình `PUBLIC_FILE_BASE_URL=https://<host-BE-thật>/files` nếu hạ tầng cần host cố định. Forwarded headers đã được bật.
- Ảnh upload thật cũ chỉ còn ở laptop thì cần chuyển file thật lên storage của server; đổi hostname không khôi phục được file đã mất. Các tài nguyên seed được sửa ở đây đều được đóng gói cùng ứng dụng.

## Triển khai

Chạy `scripts/2026-11-30_be_revision.sql` để nâng cấp DB hiện có. Script đã gộp các ALTER của `2026-11-30_web_backend_support.sql`, bổ sung sửa dữ liệu B11/B12/B16/B17, không reset dữ liệu và chạy lại được.

Không có migration trực tiếp lên Azure hay gọi GHN thật trong lần sửa này. Cần commit/push, chạy script nâng cấp trên DB đích và deploy JAR theo quy trình của nhóm. Trạng thái Azure chưa thay đổi chỉ vì code local đã sửa.

## Kết quả kiểm tra

- `mvn package`: BUILD SUCCESS, 2.508 test, 0 failure/error/skipped; có test HTTP đúng URL B1, dữ liệu B4, chặn sai kho ở B5/B6, ETA cũ và đọc file thật qua hai storage provider.
- Chạy schema PostgreSQL sinh từ entity, toàn bộ seed và migration trong PostgreSQL tạm chạy bằng WASM; migration chạy liên tiếp hai lần thành công. Đây không phải DB Azure.
- Kiểm tra các ca seed: 6 trạng thái thương lượng, 5 ca gửi lại, hồ sơ CLB đủ tài liệu/CCCD, thay đổi pháp lý hợp lệ, sổ ví khớp số dư, không còn URL localhost trong ảnh/giấy tờ mẫu và không còn ETA trước thời điểm tạo.
- Kiểm tra JAR thực tế: đủ 8 tài nguyên demo, các ảnh decode được và PDF có dữ liệu hợp lệ.
- GHN được mock trong test; cần kiểm thử sandbox với vận đơn thật sau triển khai. Chưa commit/push/deploy Azure.
