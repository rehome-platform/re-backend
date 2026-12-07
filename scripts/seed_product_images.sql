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
    ('HCM-AT-000001',   'Áo thun Uniqlo cotton trắng trơn',      'trắng',            'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796633397/products/5591c728-a2a3-4819-a429-313ff61be554.jpg', ''),
    ('HCM-AT-000002',   'Áo thun Coolmate Excool đen',           'đen',              'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796633441/products/2954de05-99d0-49e2-8950-dcd01f119d07.jpg', ''),
    ('HN-AT-000003',    'Áo thun Routine in họa tiết',           'có họa tiết in',   'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796633499/products/31ee89b3-1495-415a-af5f-56b9e4f0b02c.jpg', ''),
    ('HCM-AT-000004',   'Áo thun The Blue Tshirt form oversize', '(tuỳ chọn)',       'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796633567/products/a2df4a45-f307-45eb-9357-61e218b339a3.jpg', ''),
    ('HN-AT-000005',    'Áo thun Nike Dri-FIT xanh navy',        'xanh navy',        'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796633598/products/30585b7d-4ab6-4076-aa70-77eaac819387.png', ''),
    -- ÁO SƠ MI
    ('HCM-ASM-000006',  'Áo sơ mi Zara trắng tay dài',           'trắng',            'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399703/bapqjon3mq8sppgxd85s.jpg', ''),
    ('HCM-ASM-000007',  'Áo sơ mi Owen kẻ sọc xanh',             'kẻ sọc xanh',      'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399703/opqudnhlmig3tetq1z8y.jpg', ''),
    ('HN-ASM-000008',   'Áo sơ mi Uniqlo Oxford xanh nhạt',      'xanh nhạt',        'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399703/elljupbfvwqik8myrb1r.jpg', ''),
    ('HN-ASM-000009',   'Áo sơ mi Biluxury dài tay đen',         'đen',              'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399703/klmcxvo03ux7rywf62gr.jpg', ''),
    -- ÁO POLO
    ('HCM-AP-000010',   'Áo polo Yame xanh rêu',                 'xanh rêu',         'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399702/rezne0z7hqfcfwzvqwiv.jpg', ''),
    ('HN-AP-000011',    'Áo polo Adidas trắng viền đen',         'trắng viền đen',   'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399702/wcxylxzwpu2jga6gesos.jpg', ''),
    -- ÁO LEN
    ('HCM-AL-000012',   'Áo len H&M cổ tròn màu be',             'be',               'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399702/vmbpnlg08eqteahavmqh.jpg', ''),
    ('HN-AL-000013',    'Áo len Canifa dệt kim xám',             'xám',              'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399702/x2nodkyq7ktwsfqoajr8.jpg', ''),
    ('HN-AL-000084',    'Áo len Canifa cổ lọ nâu',               'nâu',              'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399702/na4ihgdmcm10hntwbx3m.jpg', ''),
    -- ÁO HOODIE / ÁO NỈ
    ('HCM-AHAN-000014', 'Áo hoodie Champion nỉ bông xám',        'xám',              'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399702/qifmo5dxlybcdr6am6ht.jpg', ''),
    ('HCM-AHAN-000015', 'Áo nỉ Puma cổ tròn đen',                'đen',              'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399702/qmavwrovpx23goqmclsc.jpg', ''),
    ('HN-AHAN-000016',  'Áo hoodie Converse in logo trước',      '(tuỳ chọn)',       'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399701/zzvgnjlmkqombq1dziq0.jpg', ''),
    -- ÁO KHOÁC
    ('HCM-AK-000017',   'Áo khoác jean Levi''s trucker',         'xanh jean',        'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399701/px1epjvcppn6e8wsdr9q.jpg', ''),
    ('HCM-AK-000018',   'Áo khoác gió Uniqlo chống nước',        '(tuỳ chọn)',       'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399701/ym2agnps6ehfunnih1og.jpg', ''),
    ('HN-AK-000019',    'Áo khoác bomber Zara đen',              'đen',              'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399701/t1upt6jhzpdn7hmczyct.jpg', ''),
    ('HN-AK-000020',    'Áo khoác phao Canifa lông vũ',          '(tuỳ chọn)',       'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399701/qjpomirkwclbhrmudz5y.jpg', ''),
    ('HCM-AK-000062',   'Áo khoác gió Nike xanh đen',            'xanh đen',         'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399701/l9ahj2czbc5ucwb4nujy.jpg', ''),
    -- ÁO BLAZER
    ('HCM-AB-000021',   'Áo blazer Mango xám công sở',           'xám',              'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399700/qgaax8frlhub8pt3rzsi.jpg', ''),
    ('HN-AB-000022',    'Áo blazer IVY moda dáng lửng',          '(tuỳ chọn)',       'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399700/menfz5rxas5010as5meu.jpg', ''),
    -- ÁO KIỂU
    ('HCM-AK2-000023',  'Áo kiểu Elise tay bồng trắng',          'trắng',            'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399700/mxtda3dnzrtxghzlyacl.jpg', ''),
    ('HN-AK2-000024',   'Áo kiểu Mango cổ vuông hồng',           'hồng',             'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399700/tklvkvunmfpawhrzfwuy.jpg', ''),
    -- QUẦN JEANS
    ('HCM-QJ-000025',   'Quần jeans Levi''s 501 ống đứng',       'xanh jean',        'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399700/woikdtlndxlv3t7wsq1y.jpg', ''),
    ('HCM-QJ-000026',   'Quần jeans H&M slim fit xanh đậm',      'xanh đậm',         'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399699/q1xq2fhcs5lahyuperla.jpg', ''),
    ('HN-QJ-000027',    'Quần jeans Uniqlo ống suông',           'xanh jean',        'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399699/mqhnucuhjrymjaff2aqw.jpg', ''),
    ('HCM-QJ-000028',   'Quần jeans Zara baggy xanh nhạt',       'xanh nhạt',        'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399699/gznsspmvrgxqfwfq6qtw.jpg', ''),
    ('HN-QJ-000029',    'Quần jeans Routine rách gối',           'xanh jean',        'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399699/yzu1lth8gptb6puouis3.jpg', ''),
    ('HCM-QJ-000095',   'Quần jeans H&M xanh đậm nam',           'xanh đậm',         'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399699/jhth52nrb2rxyg0zsklh.jpg', ''),
    -- QUẦN TÂY
    ('HCM-QT-000030',   'Quần tây Owen đen ống côn',             'đen',              'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399699/f4xuy86ha4q966fz442e.jpg', ''),
    ('HN-QT-000031',    'Quần tây Biluxury xám chì',             'xám chì',          'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399699/c8fhkimhcdgl7yy2rxgl.jpg', ''),
    ('HCM-QT-000032',   'Quần tây Mango nữ ống rộng',            '(tuỳ chọn)',       'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399698/ret7ssx3ujqviwefrfuh.jpg', ''),
    ('HN-QT-000086',    'Quần tây Biluxury xanh đen',            'xanh đen',         'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399698/lds50nrm4qsjotkq8lsi.jpg', ''),
    -- QUẦN KAKI
    ('HCM-QK-000033',   'Quần kaki Uniqlo be ống đứng',          'be',               'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399698/v6a1rf9kc9mvtmb9gb7i.jpg', ''),
    ('HN-QK-000034',    'Quần kaki Coolmate xanh rêu',           'xanh rêu',         'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399698/jzozoacv4yi776mcklve.jpg', ''),
    ('HCM-QK-000083',   'Quần kaki Coolmate xanh rêu đậm',       'xanh rêu đậm',     'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399698/tfkbuxexttq79fx2oayn.jpg', ''),
    -- QUẦN SHORT
    ('HCM-QS-000035',   'Quần short jeans Zara lưng cao',        'xanh jean',        'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399698/ycnyi8dlo0xivztqgmdj.jpg', ''),
    ('HN-QS-000036',    'Quần short thể thao Nike',              '(tuỳ chọn)',       'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399698/ekrraflplrsryi7jafob.jpg', ''),
    -- QUẦN JOGGER / THỂ THAO
    ('HCM-QJQTT-000037','Quần jogger Adidas 3 sọc đen',          'đen, 3 sọc trắng', 'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399698/z0pyz5vxd1zhvz8tecne.jpg', ''),
    ('HN-QJQTT-000038', 'Quần thể thao Puma co giãn',            '(tuỳ chọn)',       'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399697/yrjzr5wrzp17rjqijnxs.jpg', ''),
    -- CHÂN VÁY
    ('HCM-CV-000039',   'Chân váy xếp ly Elise đen',             'đen',              'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399697/ftpjukhpbnbya2hjsu8h.jpg', ''),
    ('HCM-CV-000040',   'Chân váy jeans H&M chữ A',              'xanh jean',        'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399697/fu8f7xupsobhet1zv9z3.jpg', ''),
    ('HN-CV-000041',    'Chân váy dài IVY moda hoa nhí',         'hoa nhí',          'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399697/mwnk6hhsnwbwgwj6okwl.jpg', ''),
    -- ĐẦM
    ('HCM-D-000042',    'Đầm dạ hội Elise đen dài',              'đen',              'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399697/qiigndjia6yxrdcxh001.jpg', ''),
    ('HCM-D-000043',    'Đầm suông Zara hoa nhí',                'hoa nhí',          'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399697/oltz5908xgbh0kk36xbt.jpg', ''),
    ('HN-D-000044',     'Đầm công sở Mango xám',                 'xám',              'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399697/psbb26cq9rfxcgf2sens.jpg', ''),
    ('HN-D-000045',     'Đầm maxi IVY moda họa tiết',            'có họa tiết',      'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399697/eaqtxrjblddddc5xcrmz.jpg', ''),
    -- VÁY LIỀN
    ('HCM-VL-000046',   'Váy liền thân H&M cổ vuông',            '(tuỳ chọn)',       'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399696/hs9qzxodxuitbzfiwb72.jpg', ''),
    ('HCM-VL-000047',   'Váy liền Mango xanh pastel',            'xanh pastel',      'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399696/bpjm1ure4snen422gkmb.jpg', ''),
    ('HN-VL-000048',    'Váy liền Elise tay ngắn đỏ',            'đỏ',               'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399696/h1zxyl8jk2zz38btpumo.jpg', ''),
    -- JUMPSUIT
    ('HCM-J-000049',    'Jumpsuit Zara ống rộng đen',            'đen',              'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399696/snhrw9iqqpj81wtypv5x.jpg', ''),
    -- ÁO DÀI
    ('HN-AD-000050',    'Áo dài truyền thống Elise lụa',         '(tuỳ chọn)',       'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399696/g3x8sjxf1uspw3fihxx3.jpg', ''),

    -- !!! #69 và #70 cũng đang bán nhưng dùng ảnh NỘI BỘ để demo THỬ ĐỒ AI.
    -- Thử đồ AI chỉ đọc được ảnh do chính storage của app sinh ra, nên nếu thay bằng link
    -- ngoài thì 2 món này hiện ảnh đẹp nhưng KHÔNG THỬ ĐỒ ĐƯỢC NỮA. Chỉ bỏ dấu -- nếu chấp nhận.
    -- ('HCM-ASM-000069', 'Áo sơ mi Uniqlo Oxford xanh tay ngắn', 'xanh',          '', ''),
    -- ('HCM-QT-000070',  'Quần tây Owen đen ống đứng',           'đen',           '', ''),

    -- =====================================================================
    -- ĐANG TRONG ĐƠN CHƯA XONG (RESERVED) - hiện trong đơn hàng / giỏ hàng
    -- =====================================================================
    ('HCM-AB-000058',   'Áo blazer Mango đen một khuy',          'đen',              'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399696/gzkkgbc0yp2lzqu5skip.jpg', ''),
    ('HN-VL-000059',    'Váy liền Elise xanh cổ tim',            'xanh',             'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399696/yv0g77tknzhmuyo0wkzj.jpg', ''),
    ('HN-AL-000060',    'Áo len Canifa cổ tim nâu',              'nâu',              'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399695/xog6gylr7xxopsotb9er.jpg', ''),
    ('HCM-AT-000061',   'Áo thun Uniqlo nữ cổ tim',              '(tuỳ chọn)',       'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399695/xflcgk5hdlzbgaoxfj46.jpg', ''),
    ('HN-AP-000071',    'Áo polo Owen trắng viền xanh',          'trắng viền xanh',  'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399695/pkcjmc3ymmzmfznn6u70.jpg', ''),
    ('HCM-ASM-000094',  'Áo sơ mi Zara kẻ nhỏ xanh',             'kẻ nhỏ xanh',      'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399695/wmqn3yd4kc8m0l0cvznd.jpg', ''),
    ('HCM-AK-000096',   'Áo khoác Uniqlo gió xanh rêu',          'xanh rêu',         'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399695/glkhhpsqwwtqxumofkyk.jpg', ''),
    ('HN-AL-000097',    'Áo len H&M cổ tròn xám',                'xám',              'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399695/jsyy0pxohqjrulg9rb85.jpg', ''),

    -- =====================================================================
    -- ĐÃ BÁN (SOLD) - hiện trong lịch sử đơn hàng
    -- =====================================================================
    ('HCM-AK-000051',   'Áo khoác dạ Uniqlo nữ cổ lọ',           '(tuỳ chọn)',       'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399694/b9gv5rulvq0wlftta9yu.jpg', ''),
    ('HCM-AT-000052',   'Áo thun Zara basic trắng',              'trắng',            'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399694/om0dbojlsp8oewrp0yq2.jpg', ''),
    ('HCM-ASM-000053',  'Áo sơ mi Zara lụa trắng',               'trắng',            'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399694/dyg7efrdqqwxahwifkkn.jpg', ''),
    ('HN-QJ-000054',    'Quần jeans Uniqlo nữ ống đứng',         'xanh jean',        'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399694/llkvnyzoamc21tqcrovu.jpg', ''),
    ('HCM-D-000055',    'Đầm Elise hoa nhí tay ngắn',            'hoa nhí',          'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399694/yholwuwmczjjsalu66yy.jpg', ''),
    ('HCM-QS-000098',   'Quần short Puma xanh navy',             'xanh navy',        'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399693/p7qxbvtqic5nvvz0hahd.jpg', ''),
    ('HN-AK2-000099',   'Áo kiểu Elise tay lỡ xanh',             'xanh',             'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399693/wbgrr2zsu92kalsu0ruc.jpg', ''),

    -- =====================================================================
    -- TRONG KHO / ĐÃ RÚT / VÔ THỪA NHẬN / TRẢ HÀNG... - chỉ thấy ở màn quản lý
    -- =====================================================================
    ('HCM-QT-000056',   'Quần tây Owen xám ống đứng',            'xám',              'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399692/zo5slvdqmydvlqzvlkdf.jpg', ''),
    ('HN-CV-000057',    'Chân váy IVY moda dáng dài',            '(tuỳ chọn)',       'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399692/nkfkpwwmmjjbacsxzffu.jpg', ''),
    ('HCM-AT-000068',   'Áo thun Nike cổ tròn bạc màu',          'bạc màu (cũ)',     'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399692/uuwnvh1iedx8oql8mgmy.jpg', ''),
    ('HCM-QK-000063',   'Quần kaki Uniqlo xanh than',            'xanh than',        'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399695/wm79dvqag8jolckv5szv.jpg', ''),
    ('HN-D-000064',     'Đầm Zara dự tiệc vai ngang',            '(tuỳ chọn)',       'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399695/lyled9ecx7m9ojpfblc5.jpg', ''),
    ('HCM-ASM-000065',  'Áo sơ mi Owen trắng dài tay',           'trắng',            'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399695/ob3oy5uovz3oju82yakd.jpg', ''),
    ('HN-AT-000066',    'Áo thun Routine xanh cổ tròn',          'xanh',             'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399695/w1iwzic9ehyslwsefinp.jpg', ''),
    ('HCM-QS-000067',   'Quần short Puma đen',                   'đen',              'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399694/hw4ghcq6uiqj2ylbf4sd.jpg', ''),
    ('HCM-AK2-000072',  'Áo kiểu Elise hoa xanh tay lỡ',         'hoa xanh',         'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399694/hgnfho5jhby6kq2e7tpi.jpg', ''),
    ('HN-QT-000073',    'Quần tây Biluxury đen ống suông',       'đen',              'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399694/ejergxitkz6xre0hul7l.jpg', ''),
    ('HCM-AT-000085',   'Áo thun Routine cổ tròn xanh rêu',      'xanh rêu',         'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399693/kvlk0vfudsezuejtnmm1.jpg', ''),
    ('HCM-QS-000087',   'Quần short Nike đen',                   'đen',              'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399694/jan8ssnnlptyv0uahsae.jpg', ''),
    ('HN-D-000088',     'Đầm Mango công sở xám',                 'xám',              'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399693/nqsxegmv7hnfuno5nxfq.jpg', ''),
    ('HCM-AK-000089',   'Áo khoác Zara dạ đen',                  'đen',              'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399693/b0culan1es4ae6tbrrq8.jpg', ''),
    ('HCM-AP-000090',   'Áo polo Routine xanh đen',              'xanh đen',         'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399693/rmin84yeljzehm6j2ebo.jpg', ''),
    ('HN-QT-000100',    'Quần tây Owen xám ống suông',           'xám',              'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399693/tivv8hkbno75hixkwqra.jpg', ''),
    ('HCM-AK-000101',   'Áo khoác gió nữ 3 lớp chống nước',      'tím',              'https://fakestoreapi.com/img/71li-ujtlUL._AC_UX679_t.png', ''),
    ('HN-QK-000091',    'Quần kaki Uniqlo nâu',                  'nâu',              'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399692/sio9ammeqvis9cd3h2mm.jpg', ''),
    ('HCM-CV-000092',   'Chân váy Zara kẻ caro',                 'kẻ caro',          'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399692/mgovrpfu3okusyo0y5yq.jpg', ''),
    ('HN-VL-000093',    'Váy liền H&M caro đỏ',                  'caro đỏ',          'https://res.cloudinary.com/dktu0nbjx/image/upload/v1796399692/lkyyhs2he21uyu7sr4rl.jpg', '')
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
