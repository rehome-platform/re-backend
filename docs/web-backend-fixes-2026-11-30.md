# API cho các sửa lỗi Web ngày 30/11/2026

> Cập nhật đợt 2 (B21): chính sách người nhận trả cước đã hủy. `/reshipment` dùng chung luồng trả phí trước bằng Ví/VNPay; chưa PAID trả 409 `RETURN_SHIP_BACK_NOT_PAID`. Các đoạn mô tả người nhận trả GHN bên dưới là lịch sử triển khai cũ.

Áp dụng cho BE ReHome sau merge develop `a56b785`. Chạy script `scripts/2026-11-30_web_backend_support.sql` trên PostgreSQL khi triển khai; script không reset DB, không thêm enum CHECK và chạy lại được. Không chạy lại `seed_demo_full.sql` trên DB đang dùng vì file seed có bước xóa dữ liệu.

## B1 / W5 - in nhãn và dùng chung luồng gửi lại hàng của develop

Tất cả API mới cần MODERATOR thuộc đúng kho của đơn hàng:

| API | Kết quả |
|---|---|
| `GET /return-requests/{id}/shipment-label?size=A5` | Nhãn chiều người mua → kho, dùng `ghnReturnTrackingCode` |
| `POST /return-requests/{id}/reshipment` | Tạo vận đơn kho → người mua cho yêu cầu INVALID đã chọn SHIP_BACK; người nhận trả cước GHN nếu chưa trả trên app |
| `GET /return-requests/{id}/reshipment-label?size=A5` | Nhãn kho → người mua, dùng `shipBackTrackingCode` đã có trong develop |

Trả `ApiResponse<ShipmentLabelResponse>` với `id`, `ghnTrackingCode`, `size`,
`printUrl`. POST trả mã vận đơn; lấy URL in bằng GET sau đó. Web mở `result.printUrl`
để in. Khổ hỗ trợ: `A5`, `80x80`, `52x70`.

Tích hợp với `ReturnShipBackServiceImpl`, dùng chung khóa bản ghi, client-order-code
`RSB-{id}`, `shipBackTrackingCode`, `shipBackStatus` và webhook của develop. Không
thêm cột vận đơn gửi lại trùng lặp. POST gọi lại trả vận đơn hiện có, không tạo thêm.

- Chưa thanh toán: GHN `payment_type_id=2`, `cod_amount=0`; lưu
  `shipBackPaymentMethod=GHN_RECIPIENT`, chuyển SHIPPING. Không trừ ví, không ghi
  doanh thu phí gửi lại và không giả lập `shipBackPaidAt`.
- Đã PAID qua ví/VNPay: dùng `payment_type_id=1` để GHN không thu thêm từ người mua;
  giữ nguyên phương thức và thời điểm trả phí. API `/ship-back/ship` của develop vẫn
  dùng cho luồng trả trước; các API trả phí và truy vấn giao dịch vẫn hoạt động.
- Đang có giao dịch VNPay chưa xác nhận: 409 `RETURN_SHIP_BACK_PAYMENT_IN_PROGRESS`;
  kiểm tra trạng thái giao dịch trước khi đổi sang người nhận trả GHN.
- Chọn nhận ở kho, đã lấy hàng, hết hạn hoặc không còn trạng thái phù hợp: không tạo vận đơn.

GET nhãn không tạo vận đơn. Chưa có vận đơn thật: 409 `SHIPMENT_NOT_CREATED`;
vận đơn demo chiều trả: 409 `GHN_FALLBACK_LABEL_UNAVAILABLE`; sai kho: 403;
không có yêu cầu: 404. GHN lỗi trả lỗi GHN, không lưu mã giả. Webhook cập nhật đúng
`shipBackStatus/shipBackDeliveredAt` của chiều gửi lại theo logic develop.

## B2 / W4b — giữ việc đóng gói đến bàn giao GHN

Tạo vận đơn chuyển đơn sang PACKED và giữ nguyên dòng queue, người nhận việc. `GET /queues?type=PACKING&mine=true` tiếp tục trả việc của Moderator đó. Mỗi dòng PACKING có thêm `status` để phân biệt PACKING/PACKED.

Khi bàn giao GHN hoặc webhook báo hàng đã được lấy/giao, queue mới được gỡ. Hủy đơn vẫn gỡ queue. Danh sách PACKING chung tự bổ sung các đơn PACKED chưa bàn giao bị bản BE cũ gỡ queue; những dòng cũ mất thông tin người nhận cần được Moderator nhận việc lại.

## B3 / W3 — trạng thái xác nhận danh tính từ BE

`GET /counter/members/{accountId}/tasks` bổ sung:

```json
{
  "identityConfirmed": true,
  "identityConfirmedAt": "2026-11-30T02:00:00Z",
  "identityExpiresAt": "2026-11-30T02:15:00Z",
  "identityConfirmedBy": "moderator-uuid"
}
```

Web đọc lại API sau F5 và sau `POST /counter/members/{accountId}/confirm-identity`. `identityConfirmed` do BE tính theo hạn 15 phút, không suy ra từ `lastWarehouseVisit`, không lưu cờ xác nhận trên trình duyệt. Khi hết hạn phải xác nhận lại.

## B7 / W32 — chọn tổ chức nhận hàng vô thừa nhận

Ô chọn dùng API hiện có `GET /api/organizations?search=...&page=0&size=20` (VERIFIED).

Body `POST /products/{id}/unclaimed/confirm-transfer` đổi sang:

```json
{"organizationId":"organization-account-uuid"}
```

`partnerOrganizationName` cũ không còn đủ để xác nhận. BE tra hồ sơ đã VERIFIED, không bị khóa, lưu `donatedToOrganizationId` và lấy tên từ DB để ghi audit. Chưa VERIFIED/bị khóa: `409 ORGANIZATION_NOT_VERIFIED`; không có hồ sơ: 404. Web không tự gửi tên thay cho định danh.

## B8 / W6 — lưu thông tin sản phẩm và quốc gia thương hiệu

- `POST /products`: thêm `color` (tối đa 100 ký tự), `description` (tối đa 10000 ký tự), nullable. Không truyền description thì lấy mô tả trên form ký gửi.
- `PUT /products/{id}`: nhận thêm `color`, `description`. Bỏ trống trường/null giữ dữ liệu cũ; chuỗi rỗng xóa nội dung. Các điều kiện kho/trạng thái/đơn hàng/yêu cầu rút hàng vẫn được kiểm tra.
- Chi tiết public và tra SKU Moderator trả `color`, `description` đã lưu.
- Script DB khôi phục mô tả từ form ký gửi cho sản phẩm cũ chưa có mô tả; không ghi đè nội dung sản phẩm đã lưu.
- `POST /brands`, `PUT /brands/{id}`, danh sách thương hiệu: thêm `country` (tối đa 100 ký tự). Update bỏ trường/null giữ quốc gia cũ; chuỗi rỗng xóa.

## B9 / W11 — ghi chú xác minh tổ chức

`POST /api/organizations/{id}/verify` nhận body tùy chọn:

```json
{"note":"Đã đối chiếu giấy tờ bản gốc"}
```

Chấp nhận cả tên `verificationNote` cho cùng trường. Tối đa 4000 ký tự. Gọi cũ không có body vẫn hoạt động. Ghi chú được lưu khi xác minh; response quyết định và `GET /api/organizations/{id}/verification` trả `verificationNote`. Xác minh lặp hồ sơ VERIFIED giữ người, ngày và ghi chú lần duyệt đầu. Ghi chú không đưa vào hồ sơ public.

## B13 / W12 + W26 — in tem A4 và trạng thái bền vững

| API | Cách dùng |
|---|---|
| `GET /products/sku-labels/pending?page=0&size=20` | Tem chưa xác nhận in của kho, gồm hàng cũ qua ngày; ON_SALE/WAREHOUSE/RESERVED |
| `POST /products/sku-labels` | Body `{"productIds":["SKU-1","SKU-2"]}`; trả một PDF A4, 3 cột, tối đa 15 tem/trang |
| `POST /products/sku-labels/printed` | Cùng body; xác nhận đã in, trả từng SKU và `labelPrintedAt` |

Mỗi lô 1–100 SKU. API in một tem cũ `GET /products/{id}/sku-label` vẫn dùng được. Download PDF không tự đánh dấu đã in vì người dùng có thể hủy hộp thoại in. Web gọi `/printed` khi người dùng xác nhận in xong; gọi lại không đổi ngày/người đã ghi lần đầu. Cả lô được kiểm tra tồn tại và quyền kho trước khi thay đổi bất kỳ dòng nào.

`GET /inventory` và tra SKU bổ sung `labelPrintedAt`, nullable nếu chưa in. Web dùng trạng thái này thay localStorage. API pending không lọc “nhập hôm nay”.

## B15 / W22 — lưu “Bỏ qua” đề xuất khóa

- `GET /ban-suggestions/{accountId}`: trả `accountId`, `dismissed`, `dismissedAt`, `dismissedBy`.
- `POST /ban-suggestions/{accountId}/dismiss`: lưu quyết định, gọi lặp giữ nguyên lần đầu.
- ADMIN được xử lý tài khoản không phải ADMIN; MODERATOR chỉ xử lý ORGANIZATION. Không cho Member gọi.
- Danh sách `/api/admin/accounts` bổ sung `banSuggestionDismissed`, `banSuggestionDismissedAt`.
- Báo cáo mới hợp lệ về tổ chức/bài viết/chiến dịch của tổ chức sẽ mở lại đề xuất. Báo cáo trùng bị từ chối không mở lại. Bỏ qua đề xuất không phải bỏ qua/xử lý các báo cáo đang có và không khóa tài khoản.

## W2 — yêu cầu đổi pháp lý không có thay đổi

BE chặn payload không có thay đổi thực tế lúc nộp và lúc duyệt. So sánh giấy tờ bao gồm loại, số, ngày cấp, cơ quan cấp và file; thay PDF cùng loại giấy vẫn được nhận là thay đổi. Web tiếp tục khóa Duyệt khi `fieldChanged` rỗng và lấy tài liệu từ detail/proposedChanges.

Seed demo đã sửa payload sai `address/contactPhone`. Script migration chỉ sửa bản ghi demo có UUID cố định nếu vẫn PENDING và còn payload cũ; không sửa hàng loạt hồ sơ thật.

## Đối chiếu các mục khác

- W1: `note` của phản hồi thương lượng và `moderatorNote` lần đề xuất đầu là hai request khác nhau; FE gửi đúng field theo API.
- W13: develop đã có `degraded_item_decision_days` trong `SystemConfigCatalog`, không thêm key trùng.
- W23: BE giữ `memberFullName`; FE đọc đúng field.
- W10 chưa được nhóm chốt nên không đổi quyết định xử lý hàng trả.
- Các mục giao diện, Việt hóa, thông báo trùng và triển khai Vercel thuộc Web.

## Phạm vi triển khai

Đây là thay đổi BE. Web vẫn cần nối các API và cập nhật giao diện. Không bao gồm W10 (nhóm chưa chốt), deploy Web/Vercel hoặc gọi thử GHN thật.

Kiểm thử trên code sau merge develop ngày 30/11/2026: toàn bộ Maven suite **2.482 test, 0 failures, 0 errors, 0 skipped**. Bao gồm in PDF A4 thật, truy vấn tem qua ngày, khôi phục queue PACKED, phân quyền kho, gửi lại trả cước GHN không trừ ví, không thu hai lần khi đã PAID và idempotency vận đơn. GHN được mock; chưa gọi GHN thật hoặc chạy migration DB triển khai. Chưa commit/push/deploy.
