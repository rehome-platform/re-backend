-- #############################################################################
-- ẢNH SẢN PHẨM DEMO - DÁN LINK ẢNH CỦA BẠN VÀO ĐÂY
-- #############################################################################
-- Cách dùng:
--   1. Chạy seed_demo_full.sql như bình thường (file đó tạo sản phẩm + ảnh mặc định).
--   2. Chạy file này NGAY SAU ĐÓ. File này thay ảnh của từng sản phẩm bằng link bạn dán.
--   Có thể chạy riêng file này bất cứ lúc nào để cập nhật ảnh, không cần seed lại cả DB.
--   Chạy lại nhiều lần cũng được, kết quả vẫn như nhau.
--
-- Mỗi dòng: (SKU, tên sản phẩm, màu, link ảnh 1, link ảnh 2)
--   - Tên và màu CHỈ ĐỂ BẠN ĐỌC khi đi tìm ảnh, sửa chúng không đổi gì trong DB.
--   - "(tuỳ chọn)" = tên sản phẩm không ghi màu, chọn ảnh màu nào cũng được.
--   - Link ảnh 1 để trống ('')  -> giữ nguyên ảnh mặc định của seed_demo_full.sql.
--   - Link ảnh 1 có giá trị     -> XOÁ ảnh cũ của sản phẩm đó, thay bằng ảnh của bạn.
--   - Link ảnh 2 không bắt buộc (ảnh phụ, hiện ở trang chi tiết).
--   - Link phải là link TRỰC TIẾP tới file ảnh (mở ra thấy mỗi ảnh, không phải trang web).
--   - Nếu link có dấu nháy đơn ' thì viết thành hai dấu '' (giống Levi''s).
--
-- Ví dụ:
--   ('HCM-AT-000001', 'Áo thun Uniqlo cotton trắng trơn', 'trắng',
--    'https://res.cloudinary.com/abc/image/upload/ao-thun-trang-1.jpg',
--    'https://res.cloudinary.com/abc/image/upload/ao-thun-trang-2.jpg'),
-- #############################################################################

DO $seed_images$
DECLARE
    r        record;
    v_count  integer := 0;
BEGIN
FOR r IN
    SELECT * FROM (VALUES
    -- =====================================================================
    -- ĐANG BÁN (ON_SALE) - hiện trên sàn, nên ưu tiên tìm ảnh đẹp cho nhóm này
    -- =====================================================================
    -- ÁO THUN
    ('HCM-AT-000001',   'Áo thun Uniqlo cotton trắng trơn',      'trắng',            '', ''),
    ('HCM-AT-000002',   'Áo thun Coolmate Excool đen',           'đen',              '', ''),
    ('HN-AT-000003',    'Áo thun Routine in họa tiết',           'có họa tiết in',   '', ''),
    ('HCM-AT-000004',   'Áo thun The Blue Tshirt form oversize', '(tuỳ chọn)',       '', ''),
    ('HN-AT-000005',    'Áo thun Nike Dri-FIT xanh navy',        'xanh navy',        '', ''),
    -- ÁO SƠ MI
    ('HCM-ASM-000006',  'Áo sơ mi Zara trắng tay dài',           'trắng',            '', ''),
    ('HCM-ASM-000007',  'Áo sơ mi Owen kẻ sọc xanh',             'kẻ sọc xanh',      '', ''),
    ('HN-ASM-000008',   'Áo sơ mi Uniqlo Oxford xanh nhạt',      'xanh nhạt',        '', ''),
    ('HN-ASM-000009',   'Áo sơ mi Biluxury dài tay đen',         'đen',              '', ''),
    -- ÁO POLO
    ('HCM-AP-000010',   'Áo polo Yame xanh rêu',                 'xanh rêu',         '', ''),
    ('HN-AP-000011',    'Áo polo Adidas trắng viền đen',         'trắng viền đen',   '', ''),
    -- ÁO LEN
    ('HCM-AL-000012',   'Áo len H&M cổ tròn màu be',             'be',               '', ''),
    ('HN-AL-000013',    'Áo len Canifa dệt kim xám',             'xám',              '', ''),
    ('HN-AL-000084',    'Áo len Canifa cổ lọ nâu',               'nâu',              '', ''),
    -- ÁO HOODIE / ÁO NỈ
    ('HCM-AHAN-000014', 'Áo hoodie Champion nỉ bông xám',        'xám',              '', ''),
    ('HCM-AHAN-000015', 'Áo nỉ Puma cổ tròn đen',                'đen',              '', ''),
    ('HN-AHAN-000016',  'Áo hoodie Converse in logo trước',      '(tuỳ chọn)',       '', ''),
    -- ÁO KHOÁC
    ('HCM-AK-000017',   'Áo khoác jean Levi''s trucker',         'xanh jean',        '', ''),
    ('HCM-AK-000018',   'Áo khoác gió Uniqlo chống nước',        '(tuỳ chọn)',       '', ''),
    ('HN-AK-000019',    'Áo khoác bomber Zara đen',              'đen',              '', ''),
    ('HN-AK-000020',    'Áo khoác phao Canifa lông vũ',          '(tuỳ chọn)',       '', ''),
    ('HCM-AK-000062',   'Áo khoác gió Nike xanh đen',            'xanh đen',         '', ''),
    -- ÁO BLAZER
    ('HCM-AB-000021',   'Áo blazer Mango xám công sở',           'xám',              '', ''),
    ('HN-AB-000022',    'Áo blazer IVY moda dáng lửng',          '(tuỳ chọn)',       '', ''),
    -- ÁO KIỂU
    ('HCM-AK2-000023',  'Áo kiểu Elise tay bồng trắng',          'trắng',            '', ''),
    ('HN-AK2-000024',   'Áo kiểu Mango cổ vuông hồng',           'hồng',             '', ''),
    -- QUẦN JEANS
    ('HCM-QJ-000025',   'Quần jeans Levi''s 501 ống đứng',       'xanh jean',        '', ''),
    ('HCM-QJ-000026',   'Quần jeans H&M slim fit xanh đậm',      'xanh đậm',         '', ''),
    ('HN-QJ-000027',    'Quần jeans Uniqlo ống suông',           'xanh jean',        '', ''),
    ('HCM-QJ-000028',   'Quần jeans Zara baggy xanh nhạt',       'xanh nhạt',        '', ''),
    ('HN-QJ-000029',    'Quần jeans Routine rách gối',           'xanh jean',        '', ''),
    ('HCM-QJ-000095',   'Quần jeans H&M xanh đậm nam',           'xanh đậm',         '', ''),
    -- QUẦN TÂY
    ('HCM-QT-000030',   'Quần tây Owen đen ống côn',             'đen',              '', ''),
    ('HN-QT-000031',    'Quần tây Biluxury xám chì',             'xám chì',          '', ''),
    ('HCM-QT-000032',   'Quần tây Mango nữ ống rộng',            '(tuỳ chọn)',       '', ''),
    ('HN-QT-000086',    'Quần tây Biluxury xanh đen',            'xanh đen',         '', ''),
    -- QUẦN KAKI
    ('HCM-QK-000033',   'Quần kaki Uniqlo be ống đứng',          'be',               '', ''),
    ('HN-QK-000034',    'Quần kaki Coolmate xanh rêu',           'xanh rêu',         '', ''),
    ('HCM-QK-000083',   'Quần kaki Coolmate xanh rêu đậm',       'xanh rêu đậm',     '', ''),
    -- QUẦN SHORT
    ('HCM-QS-000035',   'Quần short jeans Zara lưng cao',        'xanh jean',        '', ''),
    ('HN-QS-000036',    'Quần short thể thao Nike',              '(tuỳ chọn)',       '', ''),
    -- QUẦN JOGGER / THỂ THAO
    ('HCM-QJQTT-000037','Quần jogger Adidas 3 sọc đen',          'đen, 3 sọc trắng', '', ''),
    ('HN-QJQTT-000038', 'Quần thể thao Puma co giãn',            '(tuỳ chọn)',       '', ''),
    -- CHÂN VÁY
    ('HCM-CV-000039',   'Chân váy xếp ly Elise đen',             'đen',              '', ''),
    ('HCM-CV-000040',   'Chân váy jeans H&M chữ A',              'xanh jean',        '', ''),
    ('HN-CV-000041',    'Chân váy dài IVY moda hoa nhí',         'hoa nhí',          '', ''),
    -- ĐẦM
    ('HCM-D-000042',    'Đầm dạ hội Elise đen dài',              'đen',              '', ''),
    ('HCM-D-000043',    'Đầm suông Zara hoa nhí',                'hoa nhí',          '', ''),
    ('HN-D-000044',     'Đầm công sở Mango xám',                 'xám',              '', ''),
    ('HN-D-000045',     'Đầm maxi IVY moda họa tiết',            'có họa tiết',      '', ''),
    -- VÁY LIỀN
    ('HCM-VL-000046',   'Váy liền thân H&M cổ vuông',            '(tuỳ chọn)',       '', ''),
    ('HCM-VL-000047',   'Váy liền Mango xanh pastel',            'xanh pastel',      '', ''),
    ('HN-VL-000048',    'Váy liền Elise tay ngắn đỏ',            'đỏ',               '', ''),
    -- JUMPSUIT
    ('HCM-J-000049',    'Jumpsuit Zara ống rộng đen',            'đen',              '', ''),
    -- ÁO DÀI
    ('HN-AD-000050',    'Áo dài truyền thống Elise lụa',         '(tuỳ chọn)',       '', ''),

    -- !!! #69 và #70 cũng đang bán nhưng dùng ảnh NỘI BỘ để demo THỬ ĐỒ AI.
    -- Thử đồ AI chỉ đọc được ảnh do chính storage của app sinh ra, nên nếu thay bằng link
    -- ngoài thì 2 món này hiện ảnh đẹp nhưng KHÔNG THỬ ĐỒ ĐƯỢC NỮA. Chỉ bỏ dấu -- nếu chấp nhận.
    -- ('HCM-ASM-000069', 'Áo sơ mi Uniqlo Oxford xanh tay ngắn', 'xanh',          '', ''),
    -- ('HCM-QT-000070',  'Quần tây Owen đen ống đứng',           'đen',           '', ''),

    -- =====================================================================
    -- ĐANG TRONG ĐƠN CHƯA XONG (RESERVED) - hiện trong đơn hàng / giỏ hàng
    -- =====================================================================
    ('HCM-AB-000058',   'Áo blazer Mango đen một khuy',          'đen',              '', ''),
    ('HN-VL-000059',    'Váy liền Elise xanh cổ tim',            'xanh',             '', ''),
    ('HN-AL-000060',    'Áo len Canifa cổ tim nâu',              'nâu',              '', ''),
    ('HCM-AT-000061',   'Áo thun Uniqlo nữ cổ tim',              '(tuỳ chọn)',       '', ''),
    ('HN-AP-000071',    'Áo polo Owen trắng viền xanh',          'trắng viền xanh',  '', ''),
    ('HCM-ASM-000094',  'Áo sơ mi Zara kẻ nhỏ xanh',             'kẻ nhỏ xanh',      '', ''),
    ('HCM-AK-000096',   'Áo khoác Uniqlo gió xanh rêu',          'xanh rêu',         '', ''),
    ('HN-AL-000097',    'Áo len H&M cổ tròn xám',                'xám',              '', ''),

    -- =====================================================================
    -- ĐÃ BÁN (SOLD) - hiện trong lịch sử đơn hàng
    -- =====================================================================
    ('HCM-AK-000051',   'Áo khoác dạ Uniqlo nữ cổ lọ',           '(tuỳ chọn)',       '', ''),
    ('HCM-AT-000052',   'Áo thun Zara basic trắng',              'trắng',            '', ''),
    ('HCM-ASM-000053',  'Áo sơ mi Zara lụa trắng',               'trắng',            '', ''),
    ('HN-QJ-000054',    'Quần jeans Uniqlo nữ ống đứng',         'xanh jean',        '', ''),
    ('HCM-D-000055',    'Đầm Elise hoa nhí tay ngắn',            'hoa nhí',          '', ''),
    ('HCM-QS-000098',   'Quần short Puma xanh navy',             'xanh navy',        '', ''),
    ('HN-AK2-000099',   'Áo kiểu Elise tay lỡ xanh',             'xanh',             '', ''),

    -- =====================================================================
    -- TRONG KHO / ĐÃ RÚT / VÔ THỪA NHẬN / TRẢ HÀNG... - chỉ thấy ở màn quản lý
    -- =====================================================================
    ('HCM-QT-000056',   'Quần tây Owen xám ống đứng',            'xám',              '', ''),
    ('HN-CV-000057',    'Chân váy IVY moda dáng dài',            '(tuỳ chọn)',       '', ''),
    ('HCM-AT-000068',   'Áo thun Nike cổ tròn bạc màu',          'bạc màu (cũ)',     '', ''),
    ('HCM-QK-000063',   'Quần kaki Uniqlo xanh than',            'xanh than',        '', ''),
    ('HN-D-000064',     'Đầm Zara dự tiệc vai ngang',            '(tuỳ chọn)',       '', ''),
    ('HCM-ASM-000065',  'Áo sơ mi Owen trắng dài tay',           'trắng',            '', ''),
    ('HN-AT-000066',    'Áo thun Routine xanh cổ tròn',          'xanh',             '', ''),
    ('HCM-QS-000067',   'Quần short Puma đen',                   'đen',              '', ''),
    ('HCM-AK2-000072',  'Áo kiểu Elise hoa xanh tay lỡ',         'hoa xanh',         '', ''),
    ('HN-QT-000073',    'Quần tây Biluxury đen ống suông',       'đen',              '', ''),
    ('HCM-AT-000085',   'Áo thun Routine cổ tròn xanh rêu',      'xanh rêu',         '', ''),
    ('HCM-QS-000087',   'Quần short Nike đen',                   'đen',              '', ''),
    ('HN-D-000088',     'Đầm Mango công sở xám',                 'xám',              '', ''),
    ('HCM-AK-000089',   'Áo khoác Zara dạ đen',                  'đen',              '', ''),
    ('HCM-AP-000090',   'Áo polo Routine xanh đen',              'xanh đen',         '', ''),
    ('HN-QT-000100',    'Quần tây Owen xám ống suông',           'xám',              '', ''),
    ('HN-QK-000091',    'Quần kaki Uniqlo nâu',                  'nâu',              '', ''),
    ('HCM-CV-000092',   'Chân váy Zara kẻ caro',                 'kẻ caro',          '', ''),
    ('HN-VL-000093',    'Váy liền H&M caro đỏ',                  'caro đỏ',          '', '')
    ) AS t(sku, name, color, url1, url2)
LOOP
    -- Link 1 trống -> giữ ảnh mặc định của seed_demo_full.sql
    CONTINUE WHEN btrim(r.url1) = '';

    IF NOT EXISTS (SELECT 1 FROM products WHERE id = r.sku) THEN
        RAISE WARNING 'Bỏ qua %: không có sản phẩm này trong DB (đã chạy seed_demo_full.sql chưa?)', r.sku;
        CONTINUE;
    END IF;

    DELETE FROM product_photos WHERE product_id = r.sku;

    INSERT INTO product_photos (id, product_id, image_url, is_background_removed, display_order)
    VALUES (gen_random_uuid(), r.sku, btrim(r.url1), false, 0);

    IF btrim(r.url2) <> '' THEN
        INSERT INTO product_photos (id, product_id, image_url, is_background_removed, display_order)
        VALUES (gen_random_uuid(), r.sku, btrim(r.url2), false, 1);
    END IF;

    v_count := v_count + 1;
END LOOP;

RAISE NOTICE 'Đã thay ảnh cho % sản phẩm.', v_count;
END $seed_images$;
