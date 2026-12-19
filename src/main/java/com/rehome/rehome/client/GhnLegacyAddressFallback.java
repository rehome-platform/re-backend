package com.rehome.rehome.client;

import com.rehome.rehome.dto.request.GhnCreateOrderRequest;
import com.rehome.rehome.dto.response.GhnCreateOrderResponse;
import com.rehome.rehome.dto.response.GhnLegacyDistrict;
import com.rehome.rehome.dto.response.GhnLegacyProvince;
import com.rehome.rehome.dto.response.GhnLegacyWard;
import com.rehome.rehome.dto.response.GhnMasterDataResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Tu dong quy doi dia chi he 2 cap (sau 01/07/2025) sang dia chi he 3 cap cua GHN khi GHN Staging
 * loi dich vu chuyen doi dia chi moi (SEND_WARD_IS_INVALID / RECEIVE_WARD_IS_INVALID /
 * FROM_ADDRESS_CONVERT_FAIL / TO_ADDRESS_CONVERT_FAIL), de van tao duoc van don GHN that va in
 * phieu A5 GHN that.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class GhnLegacyAddressFallback {

    private static final long CACHE_TTL_NANOS = Duration.ofHours(12).toNanos();
    private static final String PROVINCES_KEY = "legacy:provinces";

    private static final List<String> CONVERSION_ERROR_MARKERS = List.of(
            "send_ward_is_invalid",
            "receive_ward_is_invalid",
            "from_address_convert_fail",
            "to_address_convert_fail",
            "ward_is_invalid",
            "phường/xã người gửi mới",
            "phường/xã người nhận mới",
            "chuyển đổi địa chỉ"
    );

    private static final List<String> EXCLUDED_DISTRICT_KEYWORDS = List.of(
            "đặc biệt", "test", "hoàng sa", "trường sa", "vật tư"
    );

    /**
     * Cac phuong he 2 cap da doi ten so voi he 3 cap (bao gom 2 kho va cac dia chi demo chinh).
     */
    private static final Map<String, LegacyHint> CURATED_HINTS = Map.ofEntries(
            Map.entry(hintKey("Hồ Chí Minh", "Phường Tân Mỹ"),
                    new LegacyHint("Hồ Chí Minh", "Quận 7", "Phường Tân Quy")),
            Map.entry(hintKey("Hồ Chí Minh", "Phường Sài Gòn"),
                    new LegacyHint("Hồ Chí Minh", "Quận 1", "Phường Bến Nghé")),
            Map.entry(hintKey("Hồ Chí Minh", "Phường Bến Thành"),
                    new LegacyHint("Hồ Chí Minh", "Quận 1", "Phường Bến Thành")),
            Map.entry(hintKey("Hồ Chí Minh", "Phường Tân Thuận"),
                    new LegacyHint("Hồ Chí Minh", "Quận 7", "Phường Tân Thuận Đông")),
            Map.entry(hintKey("Hồ Chí Minh", "Phường Tân Hưng"),
                    new LegacyHint("Hồ Chí Minh", "Quận 7", "Phường Tân Hưng")),
            Map.entry(hintKey("Hồ Chí Minh", "Phường Phú Thuận"),
                    new LegacyHint("Hồ Chí Minh", "Quận 7", "Phường Phú Thuận")),
            Map.entry(hintKey("Hà Nội", "Phường Cầu Giấy"),
                    new LegacyHint("Hà Nội", "Quận Cầu Giấy", "Phường Dịch Vọng")),
            Map.entry(hintKey("Hà Nội", "Phường Cửa Nam"),
                    new LegacyHint("Hà Nội", "Quận Hoàn Kiếm", "Phường Cửa Nam")),
            Map.entry(hintKey("Hà Nội", "Phường Hoàn Kiếm"),
                    new LegacyHint("Hà Nội", "Quận Hoàn Kiếm", "Phường Hàng Trống"))
    );

    private final GhnApi ghnApi;
    private final Map<String, CachedEntry> cache = new ConcurrentHashMap<>();

    public record LegacyAddress(
            String provinceName,
            String districtName,
            String wardName,
            Integer districtId,
            String wardCode) {
    }

    private record LegacyHint(String provinceName, String districtName, String wardName) {
    }

    private record CachedEntry(Object data, long loadedAtNanos) {
    }

    /**
     * Luon goi GHN tao van don theo dia chi he 2 cap truoc. Chi khi GHN bao loi chuyen doi dia chi
     * moi thi moi quy doi sang dia chi 3 cap hop le va goi lai GHN de lay ma van don that.
     */
    public GhnCreateOrderResponse createOrderWithFallback(
            String token, String shopId, GhnCreateOrderRequest request) {
        try {
            return ghnApi.createOrder(token, shopId, request);
        } catch (RuntimeException ex) {
            boolean usesNewAddress = Boolean.TRUE.equals(request.getIsNewFromAddress())
                    || Boolean.TRUE.equals(request.getIsNewToAddress());
            if (!usesNewAddress || !isNewAddressConversionError(ex)) {
                throw ex;
            }
            log.warn(">>>> GHN loi chuyen doi dia chi he 2 cap cho clientOrderCode={}, thu lai bang dia chi 3 cap. error={}",
                    request.getClientOrderCode(), ex.getMessage());

            GhnCreateOrderRequest legacyRequest = toLegacyCreateOrderRequest(request, token, shopId);
            if (legacyRequest == null) {
                throw ex;
            }
            log.info(">>>> Gui lai GHN bang dia chi 3 cap cho clientOrderCode={}: from=[{}, {}, {}] to=[{}, {}, {}]",
                    legacyRequest.getClientOrderCode(),
                    legacyRequest.getFromWardName(), legacyRequest.getFromDistrictName(), legacyRequest.getFromProvinceName(),
                    legacyRequest.getToWardName(), legacyRequest.getToDistrictName(), legacyRequest.getToProvinceName());
            return ghnApi.createOrder(token, shopId, legacyRequest);
        }
    }

    public static boolean isNewAddressConversionError(Throwable ex) {
        Throwable cursor = ex;
        while (cursor != null) {
            String msg = cursor.getMessage();
            if (StringUtils.hasText(msg)) {
                String lower = msg.toLowerCase(Locale.ROOT);
                for (String marker : CONVERSION_ERROR_MARKERS) {
                    if (lower.contains(marker)) {
                        return true;
                    }
                }
            }
            cursor = cursor.getCause();
        }
        return false;
    }

    public static boolean isLegacyFeeRetryableError(Throwable ex) {
        if (isNewAddressConversionError(ex)) {
            return true;
        }
        Throwable cursor = ex;
        while (cursor != null) {
            String msg = cursor.getMessage();
            if (StringUtils.hasText(msg)) {
                String lower = msg.toLowerCase(Locale.ROOT);
                if (lower.contains("corev2_tenant_order_calculate_fee")
                        || lower.contains("mã phường mới không tồn tại")
                        || lower.contains("400 bad request")) {
                    return true;
                }
            }
            cursor = cursor.getCause();
        }
        return false;
    }

    public GhnCreateOrderRequest toLegacyCreateOrderRequest(
            GhnCreateOrderRequest original, String token, String shopId) {
        if (original == null) {
            return null;
        }

        LegacyAddress legacyFrom = null;
        if (Boolean.TRUE.equals(original.getIsNewFromAddress())) {
            legacyFrom = resolveLegacyAddress(
                    original.getFromProvinceName(), original.getFromWardName(), token, shopId);
            if (legacyFrom == null) {
                return null;
            }
        }

        LegacyAddress legacyTo = null;
        if (Boolean.TRUE.equals(original.getIsNewToAddress())) {
            legacyTo = resolveLegacyAddress(
                    original.getToProvinceName(), original.getToWardName(), token, shopId);
            if (legacyTo == null) {
                return null;
            }
        }

        GhnCreateOrderRequest.GhnCreateOrderRequestBuilder builder = GhnCreateOrderRequest.builder()
                .clientOrderCode(original.getClientOrderCode())
                .fromName(original.getFromName())
                .fromPhone(original.getFromPhone())
                .toName(original.getToName())
                .toPhone(original.getToPhone())
                .weight(original.getWeight())
                .length(original.getLength())
                .width(original.getWidth())
                .height(original.getHeight())
                .content(original.getContent())
                .serviceTypeId(original.getServiceTypeId())
                .paymentTypeId(original.getPaymentTypeId())
                .codAmount(original.getCodAmount())
                .orderValue(original.getOrderValue())
                .insuranceValue(original.getInsuranceValue())
                .requiredNote(original.getRequiredNote())
                .items(original.getItems());

        if (legacyFrom != null) {
            builder.fromAddress(buildReadableAddress(
                            original.getFromAddress(), original.getFromWardName(), legacyFrom))
                    .fromWardName(legacyFrom.wardName())
                    .fromDistrictName(legacyFrom.districtName())
                    .fromProvinceName(legacyFrom.provinceName())
                    .isNewFromAddress(false);
        } else {
            builder.fromAddress(original.getFromAddress())
                    .fromWardName(original.getFromWardName())
                    .fromDistrictName(original.getFromDistrictName())
                    .fromProvinceName(original.getFromProvinceName())
                    .isNewFromAddress(original.getIsNewFromAddress());
        }

        if (legacyTo != null) {
            builder.toAddress(buildReadableAddress(
                            original.getToAddress(), original.getToWardName(), legacyTo))
                    .toWardName(legacyTo.wardName())
                    .toDistrictName(legacyTo.districtName())
                    .toProvinceName(legacyTo.provinceName())
                    .isNewToAddress(false);
        } else {
            builder.toAddress(original.getToAddress())
                    .toWardName(original.getToWardName())
                    .toDistrictName(original.getToDistrictName())
                    .toProvinceName(original.getToProvinceName())
                    .isNewToAddress(original.getIsNewToAddress());
        }

        return builder.build();
    }

    public LegacyAddress resolveLegacyAddress(
            String provinceName, String wardName, String token, String shopId) {
        if (!StringUtils.hasText(provinceName)) {
            return null;
        }
        LegacyHint hint = StringUtils.hasText(wardName)
                ? CURATED_HINTS.get(hintKey(provinceName, wardName))
                : null;
        String targetProvince = hint != null ? hint.provinceName() : provinceName;
        String targetDistrict = hint != null ? hint.districtName() : null;
        String targetWard = hint != null ? hint.wardName() : wardName;

        try {
            List<GhnLegacyProvince> provinces = loadProvinces(token, shopId);
            GhnLegacyProvince province = matchProvince(provinces, targetProvince);
            if (province != null && province.getProvinceId() != null) {
                List<GhnLegacyDistrict> districts = loadDistricts(token, shopId, province.getProvinceId());
                GhnLegacyDistrict district = matchDistrict(districts, targetDistrict, targetWard);
                if (district != null && district.getDistrictId() != null) {
                    List<GhnLegacyWard> wards = loadWards(token, shopId, district.getDistrictId());
                    GhnLegacyWard ward = matchWard(wards, targetWard);
                    if (ward != null && StringUtils.hasText(ward.getWardName())) {
                        return new LegacyAddress(
                                province.getProvinceName(),
                                district.getDistrictName(),
                                ward.getWardName(),
                                district.getDistrictId(),
                                ward.getWardCode());
                    }
                }
            }
        } catch (Exception ex) {
            log.warn(">>>> Khong tra duoc danh muc GHN 3 cap cho \"{}\", \"{}\": {}",
                    wardName, provinceName, ex.getMessage());
        }

        if (hint != null) {
            return new LegacyAddress(hint.provinceName(), hint.districtName(), hint.wardName(), null, null);
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private List<GhnLegacyProvince> loadProvinces(String token, String shopId) {
        return (List<GhnLegacyProvince>) cached(PROVINCES_KEY, () -> {
            GhnMasterDataResponse<GhnLegacyProvince> res = ghnApi.getLegacyProvinces(token, shopId);
            return res != null && res.getData() != null ? res.getData() : List.of();
        });
    }

    @SuppressWarnings("unchecked")
    private List<GhnLegacyDistrict> loadDistricts(String token, String shopId, int provinceId) {
        return (List<GhnLegacyDistrict>) cached("legacy:districts:" + provinceId, () -> {
            GhnMasterDataResponse<GhnLegacyDistrict> res = ghnApi.getLegacyDistricts(token, shopId, provinceId);
            return res != null && res.getData() != null ? res.getData() : List.of();
        });
    }

    @SuppressWarnings("unchecked")
    private List<GhnLegacyWard> loadWards(String token, String shopId, int districtId) {
        return (List<GhnLegacyWard>) cached("legacy:wards:" + districtId, () -> {
            GhnMasterDataResponse<GhnLegacyWard> res = ghnApi.getLegacyWards(token, shopId, districtId);
            return res != null && res.getData() != null ? res.getData() : List.of();
        });
    }

    private Object cached(String key, Supplier<Object> loader) {
        long now = System.nanoTime();
        CachedEntry existing = cache.get(key);
        if (existing != null && now - existing.loadedAtNanos() < CACHE_TTL_NANOS) {
            return existing.data();
        }
        Object loaded = loader.get();
        if (loaded instanceof List<?> list && !list.isEmpty()) {
            cache.put(key, new CachedEntry(loaded, now));
        }
        return loaded;
    }

    private static GhnLegacyProvince matchProvince(List<GhnLegacyProvince> provinces, String input) {
        if (provinces == null || provinces.isEmpty() || !StringUtils.hasText(input)) {
            return null;
        }
        String key = normalizeCoreProvince(input);
        for (GhnLegacyProvince p : provinces) {
            if (matchesNameOrExtension(p.getProvinceName(), p.getNameExtension(), key, true)) {
                return p;
            }
        }
        if ("huế".equals(key) || "hue".equals(key)) {
            String legacyHueKey = normalizeCoreProvince("Thừa Thiên Huế");
            for (GhnLegacyProvince p : provinces) {
                if (matchesNameOrExtension(p.getProvinceName(), p.getNameExtension(), legacyHueKey, true)) {
                    return p;
                }
            }
        }
        return null;
    }

    private static GhnLegacyDistrict matchDistrict(
            List<GhnLegacyDistrict> districts, String preferredDistrictName, String wardName) {
        if (districts == null || districts.isEmpty()) {
            return null;
        }
        List<GhnLegacyDistrict> usable = districts.stream()
                .filter(d -> d != null && d.getDistrictId() != null && StringUtils.hasText(d.getDistrictName()))
                .filter(d -> d.getSupportType() == null || d.getSupportType() != 0)
                .filter(d -> !isExcludedDistrict(d.getDistrictName()))
                .toList();
        if (usable.isEmpty()) {
            return null;
        }

        List<GhnLegacyDistrict> fullSupport = usable.stream()
                .filter(d -> Integer.valueOf(3).equals(d.getSupportType()))
                .toList();
        List<GhnLegacyDistrict> pool = fullSupport.isEmpty() ? usable : fullSupport;

        if (StringUtils.hasText(preferredDistrictName)) {
            String prefKey = normalizeCompact(preferredDistrictName);
            for (GhnLegacyDistrict d : pool) {
                if (matchesNameOrExtension(d.getDistrictName(), d.getNameExtension(), prefKey, false)) {
                    return d;
                }
            }
        }

        if (StringUtils.hasText(wardName)) {
            String wardCore = normalizeCompact(stripAdminPrefix(wardName));
            if (!wardCore.isEmpty()) {
                for (GhnLegacyDistrict d : pool) {
                    if (wardCore.equals(normalizeCompact(stripAdminPrefix(d.getDistrictName())))) {
                        return d;
                    }
                }
            }
        }

        for (GhnLegacyDistrict d : pool) {
            String lower = d.getDistrictName().toLowerCase(Locale.ROOT);
            if (lower.startsWith("quận ") || lower.startsWith("thành phố ")) {
                return d;
            }
        }
        return pool.get(0);
    }

    private static GhnLegacyWard matchWard(List<GhnLegacyWard> wards, String targetWardName) {
        if (wards == null || wards.isEmpty()) {
            return null;
        }
        List<GhnLegacyWard> usable = wards.stream()
                .filter(w -> w != null && StringUtils.hasText(w.getWardName()) && StringUtils.hasText(w.getWardCode()))
                .filter(w -> w.getSupportType() == null || w.getSupportType() != 0)
                .toList();
        if (usable.isEmpty()) {
            return null;
        }
        List<GhnLegacyWard> fullSupport = usable.stream()
                .filter(w -> Integer.valueOf(3).equals(w.getSupportType()))
                .toList();
        List<GhnLegacyWard> pool = fullSupport.isEmpty() ? usable : fullSupport;

        if (StringUtils.hasText(targetWardName)) {
            String fullKey = normalizeCompact(targetWardName);
            for (GhnLegacyWard w : pool) {
                if (matchesNameOrExtension(w.getWardName(), w.getNameExtension(), fullKey, false)) {
                    return w;
                }
            }
            String coreKey = normalizeCompact(stripAdminPrefix(targetWardName));
            if (!coreKey.isEmpty()) {
                for (GhnLegacyWard w : pool) {
                    if (coreKey.equals(normalizeCompact(stripAdminPrefix(w.getWardName())))) {
                        return w;
                    }
                }
            }
        }
        return pool.get(0);
    }

    private static boolean isExcludedDistrict(String districtName) {
        String lower = districtName.toLowerCase(Locale.ROOT);
        for (String keyword : EXCLUDED_DISTRICT_KEYWORDS) {
            if (lower.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesNameOrExtension(
            String canonical, List<String> extensions, String targetKey, boolean provinceMode) {
        if (StringUtils.hasText(canonical)) {
            String norm = provinceMode ? normalizeCoreProvince(canonical) : normalizeCompact(canonical);
            if (targetKey.equals(norm)) {
                return true;
            }
        }
        if (extensions != null) {
            for (String alias : extensions) {
                if (StringUtils.hasText(alias)) {
                    String norm = provinceMode ? normalizeCoreProvince(alias) : normalizeCompact(alias);
                    if (targetKey.equals(norm)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static String buildReadableAddress(
            String originalDetail, String originalWardName, LegacyAddress legacy) {
        List<String> parts = new ArrayList<>();
        if (StringUtils.hasText(originalDetail)) {
            parts.add(originalDetail.trim());
        }
        addIfNotContained(parts, originalWardName);
        addIfNotContained(parts, legacy.wardName());
        addIfNotContained(parts, legacy.districtName());
        addIfNotContained(parts, legacy.provinceName());
        return String.join(", ", parts);
    }

    private static void addIfNotContained(List<String> parts, String value) {
        if (!StringUtils.hasText(value)) {
            return;
        }
        String trimmed = value.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        boolean exists = parts.stream().anyMatch(p -> p.toLowerCase(Locale.ROOT).contains(lower));
        if (!exists) {
            parts.add(trimmed);
        }
    }

    private static String hintKey(String provinceName, String wardName) {
        return normalizeCoreProvince(provinceName) + "|" + normalizeCompact(wardName);
    }

    private static String normalizeCoreProvince(String value) {
        if (value == null) {
            return "";
        }
        String s = value.trim().toLowerCase(Locale.ROOT);
        s = s.replaceFirst("^(thành phố|thanh pho|tp\\.?|tỉnh|tinh)\\s+", "");
        return normalizeCompact(s);
    }

    private static String stripAdminPrefix(String value) {
        if (value == null) {
            return "";
        }
        return value.trim().replaceFirst(
                "(?i)^(phường|phuong|xã|xa|thị trấn|thi tran|đặc khu|dac khu|quận|quan|huyện|huyen|thành phố|thanh pho|thị xã|thi xa|tp\\.?)\\s+",
                "");
    }

    private static String normalizeCompact(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(value.length());
        for (char c : value.toLowerCase(Locale.ROOT).toCharArray()) {
            if (Character.isLetterOrDigit(c)) {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
