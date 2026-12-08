-- B56 (08/12/2026): ca hàng xuống cấp lưu giá gốc + hoa hồng đã dùng tính tiền đền, và sửa ghi chú
-- giao dịch ví đền bù theo đúng phương án.
-- PostgreSQL; chạy lại nhiều lần vẫn an toàn. Chạy SAU khi deploy (app đã tạo cột mới bằng ddl-auto),
-- các ADD COLUMN IF NOT EXISTS chỉ để script tự đủ nếu chạy trước.
--
-- Không bắt buộc cho app chạy: ca thiếu snapshot thì API tự tính lại và chỉ trả basePrice/commissionRate
-- khi ra đúng compensation_amount. Script này ghi hẳn snapshot vào DB để sau này giá món đổi cũng không mất.
BEGIN;

ALTER TABLE degraded_item_cases ADD COLUMN IF NOT EXISTS base_price numeric(19, 2);
ALTER TABLE degraded_item_cases ADD COLUMN IF NOT EXISTS commission_rate numeric(10, 6);

-- 1) RETURN_SHIPPING: giá lúc bán + hoa hồng áp dụng của món trong đơn bị trả (đã là snapshot, chính xác).
UPDATE degraded_item_cases c
SET base_price = oi.price_at_order,
    commission_rate = oi.commission_rate_applied
FROM return_requests rr
JOIN order_items oi ON oi.order_id = rr.order_id
WHERE c.return_request_id = rr.id
  AND oi.product_id = c.product_id
  AND c.base_price IS NULL
  AND round(oi.price_at_order - oi.price_at_order * oi.commission_rate_applied, 2) = c.compensation_amount;

-- 2) STORAGE: giá hiện tại + hoa hồng kỳ hiện tại. Chỉ ghi khi tính lại ra đúng compensation_amount,
--    tức giá / kỳ chưa đổi từ lúc mở ca; ca nào lệch thì để NULL chứ không ghi một phép tính sai.
UPDATE degraded_item_cases c
SET base_price = x.price,
    commission_rate = x.rate
FROM (
    SELECT p.id AS product_id,
           p.current_price AS price,
           CASE p.current_term WHEN 1 THEN r.commission_rate_term1
                               WHEN 2 THEN r.commission_rate_term2
                               ELSE r.commission_rate_term3 END AS rate
    FROM products p
    JOIN consignment_receipts r ON r.id = p.consignment_receipt_id
) x
WHERE x.product_id = c.product_id
  AND c.return_request_id IS NULL
  AND c.base_price IS NULL
  AND round(x.price - x.price * x.rate, 2) = c.compensation_amount;

-- 3) Ghi chú giao dịch DEGRADED_COMPENSATION (cả dòng MEMBER và dòng đối ứng PLATFORM): trước B56 mọi
--    phương án đều ghi "Đền bù hàng xuống cấp - sản phẩm <mã>". Giữ nguyên đuôi " - sản phẩm <mã>".
UPDATE wallet_transactions t
SET note = 'Đền bù một phần hàng xuống cấp - sản phẩm ' || c.product_id
FROM degraded_item_cases c
WHERE t.related_degraded_item_case_id = c.id
  AND t.type = 'DEGRADED_COMPENSATION'
  AND c.choice = 'PARTIAL_WITH_ITEM_BACK'
  AND t.note = 'Đền bù hàng xuống cấp - sản phẩm ' || c.product_id;

UPDATE wallet_transactions t
SET note = 'Đền bù 100% hàng xuống cấp (quá hạn chọn phương án) - sản phẩm ' || c.product_id
FROM degraded_item_cases c
WHERE t.related_degraded_item_case_id = c.id
  AND t.type = 'DEGRADED_COMPENSATION'
  AND c.choice = 'UNCLAIMED'
  AND t.note = 'Đền bù hàng xuống cấp - sản phẩm ' || c.product_id;

COMMIT;

-- Kiểm tra sau khi chạy:
-- SELECT c.product_id, c.choice, c.compensation_amount, c.paid_amount, c.base_price, c.commission_rate, t.note
-- FROM degraded_item_cases c
-- LEFT JOIN wallet_transactions t
--        ON t.related_degraded_item_case_id = c.id AND t.wallet_type = 'MEMBER'
-- ORDER BY c.created_at DESC;
