-- #############################################################################
-- ẢNH CHIẾN DỊCH / BÀI ĐĂNG CỘNG ĐỒNG / LOGO TỔ CHỨC - DÁN LINK ẢNH VÀO ĐÂY
-- #############################################################################
-- Cách dùng:
--   1. Chạy seed_demo_full.sql như bình thường.
--   2. Chạy file này NGAY SAU ĐÓ. File này thay ảnh bằng link bạn dán.
--   Có thể chạy riêng file này bất cứ lúc nào để cập nhật ảnh, không cần seed lại cả DB.
--   Chạy lại nhiều lần cũng được, kết quả vẫn như nhau.
--
-- Quy tắc chung:
--   - Ô link để trống ('')  -> giữ nguyên ảnh đang có trong seed_demo_full.sql.
--   - Ô link có giá trị     -> thay bằng ảnh của bạn.
--   - Tên / mô tả trong từng dòng CHỈ ĐỂ BẠN ĐỌC khi đi tìm ảnh, sửa chúng không đổi gì trong DB.
--   - Link phải là link TRỰC TIẾP tới file ảnh (mở ra thấy mỗi ảnh, không phải trang web).
--   - Nếu link có dấu nháy đơn ' thì viết thành hai dấu ''.
--   - Các link dưới đây ĐÃ được gộp vào seed_demo_full.sql (bước 4 logo, bước 16 chiến
--     dịch + bài đăng). Đổi ảnh luôn thì sửa CẢ HAI file, hoặc chỉ sửa file này rồi chạy
--     nó sau seed_demo_full.sql.
--
-- Ví dụ một dòng chiến dịch:
--   ('d1000000-0000-4000-8000-000000000001', 'Áo ấm cho em - Mùa đông 2026', 'OPEN',
--    'https://res.cloudinary.com/abc/image/upload/ao-am-cho-em.jpg'),
-- #############################################################################

DO $seed_campaign_post_images$
DECLARE
    r        record;
    v_url    text;
    v_count  integer;
BEGIN

-- =============================================================================
-- 1. ẢNH BÌA CHIẾN DỊCH (campaigns.cover_url) - mỗi chiến dịch 1 ảnh
-- =============================================================================
-- Cả 4 chiến dịch đều của tổ chức Ánh Dương (org1@rehome.com).
v_count := 0;
FOR r IN
    SELECT * FROM (VALUES
    -- id chiến dịch,                          tên chiến dịch,                       trạng thái,          link ảnh bìa
    ('d1000000-0000-4000-8000-000000000001', 'Áo ấm cho em - Mùa đông 2026',      'OPEN',              'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796402365/eyfcusqx5pxdqwoinxxt.jpg'),
    ('d1000000-0000-4000-8000-000000000002', 'Tủ quần áo 0 đồng - Phường Tân Mỹ', 'OPEN',              'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796402366/dvhgyn3cvj4kdqrcrd91.webp'),
    ('d1000000-0000-4000-8000-000000000003', 'Tết ấm 2026 - Chia sẻ áo dài',      'CLOSED',            'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796402317/yedee5vdwzkf6oasxwrj.jpg'),
    ('d1000000-0000-4000-8000-000000000004', 'Giải cứu đồ cũ cuối năm',           'OPEN (đã hết hạn)', 'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796402317/rqy0py7liftkym0ckjv4.jpg')
    ) AS t(id, title, status, url)
LOOP
    CONTINUE WHEN btrim(r.url) = '';
    UPDATE campaigns SET cover_url = btrim(r.url) WHERE id = r.id::uuid;
    IF NOT FOUND THEN
        RAISE WARNING 'Bỏ qua chiến dịch %: không có trong DB (đã chạy seed_demo_full.sql chưa?)', r.id;
        CONTINUE;
    END IF;
    v_count := v_count + 1;
END LOOP;
RAISE NOTICE 'Đã thay ảnh bìa cho % chiến dịch.', v_count;

-- =============================================================================
-- 2. ẢNH BÀI ĐĂNG CỘNG ĐỒNG (community_post_photos) - tối đa 3 ảnh mỗi bài
-- =============================================================================
--   - Link 1 trống -> giữ nguyên ảnh cũ của bài đó.
--   - Link 1 có giá trị -> XOÁ toàn bộ ảnh cũ của bài, thay bằng các link bạn điền (1-3 ảnh).
--   - Link 2, 3 không bắt buộc.
v_count := 0;
FOR r IN
    SELECT * FROM (VALUES
    -- id bài viết,                            nội dung (tóm tắt),                                       link 1, link 2, link 3
    -- Bài 1 (đang hiện) - đang có 2 ảnh mẫu: cảnh nhận đồ quyên góp áo ấm
    ('d4000000-0000-4000-8000-000000000001', 'Ngày đầu chiến dịch Áo ấm cho em, nhận hơn 80 món',     'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796402317/vugjbmxkxb2scrhorpmk.jpg', '', ''),
    -- Bài 2 (đang hiện) - đang có 1 ảnh mẫu: tổng kết, trao áo dài cho cô giáo/học sinh
    ('d4000000-0000-4000-8000-000000000002', 'Tổng kết Tết ấm 2026: 312 món tới 180 cô giáo, học sinh', 'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796402317/y0z2oal6wiff0zp7w7ff.jpg', '', ''),
    -- Bài 3 (ĐÃ BỊ GỠ do vi phạm) - hiện không có ảnh, chỉ thấy ở màn quản lý. Không bắt buộc.
    ('d4000000-0000-4000-8000-000000000003', 'Bài bị gỡ: kêu gọi chuyển khoản riêng ngoài nền tảng', 'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796402509/ou5o8ozhmpotidfenfky.jpg', '', '')
    ) AS t(id, summary, url1, url2, url3)
LOOP
    CONTINUE WHEN btrim(r.url1) = '';

    IF NOT EXISTS (SELECT 1 FROM community_posts WHERE id = r.id::uuid) THEN
        RAISE WARNING 'Bỏ qua bài viết %: không có trong DB (đã chạy seed_demo_full.sql chưa?)', r.id;
        CONTINUE;
    END IF;

    DELETE FROM community_post_photos WHERE post_id = r.id::uuid;
    FOREACH v_url IN ARRAY ARRAY[r.url1, r.url2, r.url3] LOOP
        IF btrim(v_url) <> '' THEN
            INSERT INTO community_post_photos (id, post_id, image_url)
            VALUES (gen_random_uuid(), r.id::uuid, btrim(v_url));
        END IF;
    END LOOP;

    v_count := v_count + 1;
END LOOP;
RAISE NOTICE 'Đã thay ảnh cho % bài đăng.', v_count;

-- =============================================================================
-- 3. LOGO TỔ CHỨC (organization_profiles.logo_url) - hiện cạnh tên tổ chức trên
--    chiến dịch, bài đăng và trang tổ chức. Hiện cả 4 tổ chức đều chưa có logo.
-- =============================================================================
-- Nên dùng ảnh vuông, nền trơn. Ánh Dương là quan trọng nhất (có chiến dịch + bài đăng).
v_count := 0;
FOR r IN
    SELECT * FROM (VALUES
    -- account_id tổ chức,                     tên hiển thị,                  trạng thái duyệt, link logo
    ('2a000000-0000-4000-8000-000000000031', 'Ánh Dương',                   'ĐÃ DUYỆT',       'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796402657/kbnzz8somir3ikj7teoz.png'),
    ('2a000000-0000-4000-8000-000000000032', 'CLB Thiện nguyện Sinh viên',  'CHỜ DUYỆT',      'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796402656/gaidxrkqcde68epbycni.jpg'),
    ('2a000000-0000-4000-8000-000000000033', 'Hy Vọng Mới',                 'BỊ TỪ CHỐI',     'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796402655/abiq4asdxuxtjv1dz7py.jpg'),
    ('2a000000-0000-4000-8000-000000000034', 'CTĐ Phường Tân Mỹ',           'ĐÃ DUYỆT',       'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796402656/drkhopjqxzzswma217kw.jpg')
    ) AS t(id, name, verification, url)
LOOP
    CONTINUE WHEN btrim(r.url) = '';
    UPDATE organization_profiles SET logo_url = btrim(r.url) WHERE account_id = r.id::uuid;
    IF NOT FOUND THEN
        RAISE WARNING 'Bỏ qua tổ chức %: không có trong DB (đã chạy seed_demo_full.sql chưa?)', r.id;
        CONTINUE;
    END IF;
    v_count := v_count + 1;
END LOOP;
RAISE NOTICE 'Đã thay logo cho % tổ chức.', v_count;

END $seed_campaign_post_images$;
