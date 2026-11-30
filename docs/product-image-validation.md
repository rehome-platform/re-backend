# Kiểm tra ảnh sản phẩm bằng Gemini

## API và chính sách

Áp dụng cho `POST /uploads?folder=PRODUCTS` (multipart `file`) và
`POST /uploads/batch?folder=PRODUCTS` (multipart `files`). Request, phân quyền và
`UploadedFileResponse` giữ nguyên. Các folder khác giữ hành vi upload cũ.

Luồng xử lý:

1. Kiểm tra kích thước, định dạng và chữ ký file.
2. Gửi bytes ảnh thật cho Gemini để phân loại sản phẩm chính.
3. Chỉ nhận `TOP` (áo) hoặc `BOTTOM` (quần, bao gồm quần short).
4. Khi hợp lệ, lưu **nguyên bytes và định dạng ảnh gốc**, rồi trả URL.

Ảnh có người/mannequin mặc quần hoặc áo vẫn được chấp nhận khi sản phẩm rõ ràng.
Không cắt người, tách đồ, xóa nền hoặc tạo lại ảnh. Không cần SCHP, worker Python
hay dịch vụ tách ảnh local. Các ảnh đã upload trước đây không bị sửa hoặc xóa.

Váy/đầm, chân váy, jumpsuit, giày, túi, phụ kiện, xe đạp và ảnh không nhận diện rõ
bị từ chối. Tên file và chữ trong ảnh không phải bằng chứng ảnh hợp lệ.

| HTTP | Code | Hành vi |
| --- | --- | --- |
| 200 | Không có code lỗi | Lưu ảnh gốc và trả `UploadedFileResponse` |
| 400 | `PRODUCT_IMAGE_NOT_CLOTHING` | Không lưu; yêu cầu ảnh rõ quần hoặc áo |
| 503 | `PRODUCT_IMAGE_VALIDATION_UNAVAILABLE` | Không lưu; chưa phân loại được ảnh do thiếu key, lỗi mạng/provider hoặc kết quả sai |
| 413 | `FILE_TOO_LARGE` | Vượt giới hạn kích thước upload/inline |

Thông báo ảnh không hợp lệ: "Ảnh sản phẩm phải hiển thị rõ quần hoặc áo. Vui lòng chọn ảnh khác."
Với batch, tất cả ảnh phải được kiểm tra xong trước khi bắt đầu lưu bất kỳ ảnh nào.
Lỗi AI bổ sung `result.fileIndex` bắt đầu từ **0**. Lỗi storage vẫn theo hành vi cũ,
không có rollback file tự động.

## Cấu hình

| Biến môi trường | Mặc định / fallback |
| --- | --- |
| `GEMINI_UPLOAD_API_KEY` | `GEMINI_OUTFIT_API_KEY`, rồi `GEMINI_API_KEY` |
| `GEMINI_UPLOAD_MODEL` | `GEMINI_OUTFIT_MODEL`, rồi `gemini-3.1-flash-lite` |
| `GEMINI_UPLOAD_CONNECT_TIMEOUT_SECONDS` | `3` |
| `GEMINI_UPLOAD_READ_TIMEOUT_SECONDS` | `60` |

Không commit key hoặc trả key cho client. Nếu biến ưu tiên khai báo nhưng rỗng,
Spring giữ giá trị rỗng; bỏ biến đó để dùng fallback. Restart BE sau khi đổi cấu hình.
Chỉ cần model nhận diện ảnh, không cần model tạo ảnh hoặc model mask.

## Chẩn đoán

Client đọc tối đa 1 MB phản hồi, giải mã JSON riêng và hỗ trợ gzip. Không log key,
bytes ảnh hoặc body lỗi provider.

```text
Gemini product image validation failed: model=gemini-3.1-flash-lite reason=HTTP_ERROR httpStatus=429 providerStatus=RESOURCE_EXHAUSTED elapsedMs=930
```

- HTTP 400: request; 401/403: key/quyền; 404: model/tài nguyên; 429: quota/rate limit; 5xx: upstream.
- `TIMEOUT`: chờ kết nối/phản hồi quá lâu, không có nghĩa ảnh sai loại.
- `DNS_ERROR`, `TLS_ERROR`, `CONNECTION_FAILED`, `NETWORK_ACCESS_DENIED`, `CONNECTION_RESET`,
  `NETWORK_UNREACHABLE`: kiểm tra kết nối tương ứng.
- `INCOMPLETE_CLASSIFICATION`, `MAX_TOKENS`, `INVALID_CLASSIFICATION`: kết quả chưa hoàn tất/sai schema.
- Không tự retry hoặc bỏ qua kiểm tra khi Gemini lỗi. Lỗi kỹ thuật trả 503 thay vì lỗi ảnh không phải quần áo 400.

## Test Swagger

1. Restart BE và Authorize trong Swagger.
2. Mở `POST /uploads`, chọn `folder=PRODUCTS`, đính kèm ảnh áo/quần (có người mặc cũng được).
3. Execute; mở `result.url` và kiểm tra ảnh giữ nguyên người/nền/định dạng gốc.
4. Upload ảnh xe đạp: phải trả 400 `PRODUCT_IMAGE_NOT_CLOTHING`, không lưu file.
5. Nếu Gemini lỗi/quá hạn chờ: phải trả 503 `PRODUCT_IMAGE_VALIDATION_UNAVAILABLE`.
