-- B49/B50 (07/12/2026): nguồn ca hàng xuống cấp, hạn lấy món, action trả hàng DEGRADED.
-- PostgreSQL; chạy lại nhiều lần vẫn an toàn. Chạy SAU khi deploy (app đã tạo cột mới bằng ddl-auto),
-- các ADD COLUMN IF NOT EXISTS chỉ để script tự đủ nếu chạy trước.
--
-- ddl-auto=update không sửa CHECK constraint enum mà Hibernate đã tạo, nên phải drop tay, nếu không:
--   * return_requests.item_action = 'DEGRADED'                 -> vi phạm CHECK khi báo hỏng hàng trả
--   * products.unclaimed_reason   = 'DEGRADED_NOT_PICKED_UP'   -> vi phạm CHECK khi quá hạn lấy món
--   * notifications.type          = 'DEGRADED_ITEM'            -> vi phạm CHECK khi gửi thông báo ca xuống cấp
-- Mỗi constraint được nhận diện bằng một giá trị chỉ enum đó có, để không drop nhầm constraint khác.
BEGIN;

ALTER TABLE degraded_item_cases ADD COLUMN IF NOT EXISTS source varchar(32);
ALTER TABLE degraded_item_cases ADD COLUMN IF NOT EXISTS pickup_deadline timestamptz;
ALTER TABLE degraded_item_cases ADD COLUMN IF NOT EXISTS pickup_reminder_sent_at timestamptz;
ALTER TABLE degraded_item_cases ADD COLUMN IF NOT EXISTS pickup_expired_at timestamptz;

-- Ca cũ: gắn yêu cầu trả hàng = hỏng khi trả về, còn lại = hỏng khi bảo quản (giống resolvedSource() trong code).
UPDATE degraded_item_cases
SET source = CASE WHEN return_request_id IS NOT NULL THEN 'RETURN_SHIPPING' ELSE 'STORAGE' END
WHERE source IS NULL;

-- Cố ý KHÔNG backfill pickup_deadline cho các ca PARTIAL_WITH_ITEM_BACK cũ: đặt hạn lùi về quá khứ
-- sẽ làm job chuyển ngay các món đó sang vô thừa nhận. Ca cũ giữ pickup_deadline NULL = không tự hết hạn.

DO $$
DECLARE r record;
BEGIN
  FOR r IN
    SELECT conrelid::regclass AS tbl, conname
    FROM pg_constraint
    WHERE contype = 'c'
      AND (
        (conrelid = 'return_requests'::regclass     AND pg_get_constraintdef(oid) ILIKE '%RETURN_TO_SELLER%')
     OR (conrelid = 'products'::regclass            AND pg_get_constraintdef(oid) ILIKE '%INVALID_RETURN_NOT_COLLECTED%')
     OR (conrelid = 'notifications'::regclass       AND pg_get_constraintdef(oid) ILIKE '%VOUCHER_ISSUED%')
     OR (conrelid = 'degraded_item_cases'::regclass AND pg_get_constraintdef(oid) ILIKE '%RETURN_SHIPPING%')
      )
  LOOP
    EXECUTE format('ALTER TABLE %s DROP CONSTRAINT %I', r.tbl, r.conname);
  END LOOP;
END $$;

COMMIT;
