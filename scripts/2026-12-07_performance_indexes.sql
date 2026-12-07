-- Index tăng tốc truy vấn (giai đoạn tối ưu 2, 2026-12-07).
--
-- Các index 1-9 đã được khai báo bằng @Index trên entity, nên ddl-auto: update sẽ tự tạo khi app khởi động.
-- Chạy script này bằng tay TRƯỚC khi deploy chỉ để tạo chúng bằng CONCURRENTLY (không khóa ghi bảng
-- trong lúc build index). Chạy lại nhiều lần vẫn an toàn nhờ IF NOT EXISTS; tên index trùng với @Index
-- nên Hibernate sẽ thấy đã có và bỏ qua.
--
-- LƯU Ý: CREATE INDEX CONCURRENTLY không chạy được bên trong transaction. Trong psql chạy thẳng file;
-- trong pgAdmin / Supabase SQL editor tắt auto-transaction hoặc chạy từng câu một.

-- 1. Lịch sử ví của Member (lọc wallet_id, sắp xếp created_at DESC)
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_wallet_transactions_wallet_created
    ON wallet_transactions (wallet_id, created_at);

-- 2. IPN / return URL của VNPay tra payments theo mã giao dịch
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_payments_vnp_txn_ref
    ON payments (vnp_txn_ref);

-- 3-4. Phiếu ký gửi theo Member / theo kho của Moderator
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_consignment_forms_member_status
    ON consignment_forms (member_id, status);
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_consignment_forms_warehouse_status
    ON consignment_forms (warehouse_id, status);

-- 5. Truy vấn con "biên nhận mới nhất của phiếu" (ConsignmentFormRepository)
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_consignment_receipts_form_created
    ON consignment_receipts (consignment_form_id, created_at);

-- 6. Người theo dõi một tổ chức (thông báo cho follower, đếm follower)
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_follows_organization
    ON follows (organization_id);

-- 7. Sổ địa chỉ giao hàng của Member
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_shipping_addresses_member
    ON shipping_addresss (member_id);

-- 8. Đơn hàng theo kho (màn hình + đếm trạng thái của Moderator)
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_orders_warehouse_status
    ON orders (warehouse_id, status);

-- 9. Job tự hoàn thành đơn + payout (chạy mỗi phút)
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_orders_status_auto_complete
    ON orders (status, auto_complete_deadline);

-- 10. (TÙY CHỌN, chỉ cần khi catalogue lên tới hàng nghìn sản phẩm) tìm kiếm GET /products?search=
--     dùng LIKE '%từ khóa%' trên name_normalized, B-tree không dùng được nên Postgres quét cả bảng.
--     Index trigram cho phép dùng index với LIKE '%...%'. Không khai báo trên entity vì H2 của test
--     không có pg_trgm. Bỏ comment 2 dòng dưới để tạo:
-- CREATE EXTENSION IF NOT EXISTS pg_trgm;
-- CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_products_name_normalized_trgm
--     ON products USING gin (name_normalized gin_trgm_ops);

-- Kiểm tra sau khi chạy (mọi index phải có indisvalid = true; nếu false thì DROP rồi tạo lại):
-- SELECT c.relname AS index_name, i.indisvalid
-- FROM pg_index i JOIN pg_class c ON c.oid = i.indexrelid
-- WHERE c.relname IN ('idx_wallet_transactions_wallet_created', 'idx_payments_vnp_txn_ref',
--                     'idx_consignment_forms_member_status', 'idx_consignment_forms_warehouse_status',
--                     'idx_consignment_receipts_form_created', 'idx_follows_organization',
--                     'idx_shipping_addresses_member', 'idx_orders_warehouse_status',
--                     'idx_orders_status_auto_complete', 'idx_products_name_normalized_trgm');
