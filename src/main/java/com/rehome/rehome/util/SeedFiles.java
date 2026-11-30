package com.rehome.rehome.util;

import com.rehome.rehome.exception.AppException;
import com.rehome.rehome.exception.ErrorCode;
import java.io.IOException;
import java.net.URI;
import java.util.Map;
import java.util.Optional;
import org.springframework.core.io.ClassPathResource;

/** Immutable demo files included in the JAR; never fetches a user-supplied URL. */
public final class SeedFiles {
    private static final Map<String, String> RESOURCES = Map.ofEntries(
            Map.entry("/files/seed/tryon/top.png", "seed/tryon/top.png"),
            Map.entry("/files/seed/tryon/bottom.png", "seed/tryon/bottom.png"),
            Map.entry("/files/seed/try-on/226eff4c-4041-4c9e-8130-a9a83900cfc3.png", "seed/try-on/226eff4c-4041-4c9e-8130-a9a83900cfc3.png"),
            Map.entry("/files/seed/try-on/2373914e-b046-4446-a963-d504e6fd618f.png", "seed/try-on/2373914e-b046-4446-a963-d504e6fd618f.png"),
            Map.entry("/files/seed/try-on/6319d20c-e099-48ca-9dc2-11bd38f3d266.png", "seed/try-on/6319d20c-e099-48ca-9dc2-11bd38f3d266.png"),
            Map.entry("/files/organization-documents/f6a1b2c3-0001-4a00-8000-000000000001.jpg", "seed/legal/demo-cccd-front.jpg"),
            Map.entry("/files/organization-documents/f6a1b2c3-0001-4a00-8000-000000000002.jpg", "seed/legal/demo-cccd-back.jpg"),
            Map.entry("/files/organization-documents/f6a1b2c3-0001-4a00-8000-000000000003.pdf", "seed/legal/demo-legal-document.pdf"),
            Map.entry("/files/organization-documents/demo-cccd-front.jpg", "seed/legal/demo-cccd-front.jpg"),
            Map.entry("/files/organization-documents/demo-cccd-back.jpg", "seed/legal/demo-cccd-back.jpg"),
            Map.entry("/files/organization-documents/demo-legal-document.pdf", "seed/legal/demo-legal-document.pdf"));

    private SeedFiles() { }

    public static String canonicalPath(String path) {
        if ("/files/products/seed-tryon-top.png".equals(path)) return "/files/seed/tryon/top.png";
        if ("/files/products/seed-tryon-bottom.png".equals(path)) return "/files/seed/tryon/bottom.png";
        if (path != null && path.startsWith("/files/try-on/")) {
            String candidate = "/files/seed/try-on/" + path.substring("/files/try-on/".length());
            if (RESOURCES.containsKey(candidate)) return candidate;
        }
        return path;
    }

    public static Optional<byte[]> load(String url) {
        if (url == null) return Optional.empty();
        String path;
        try { path = URI.create(url).getPath(); }
        catch (IllegalArgumentException failure) { return Optional.empty(); }
        if (path == null) return Optional.empty();
        String resource = RESOURCES.get(canonicalPath(path));
        if (resource == null) return Optional.empty();
        try (var input = new ClassPathResource(resource).getInputStream()) {
            return Optional.of(input.readAllBytes());
        } catch (IOException failure) {
            throw new AppException(ErrorCode.FILE_READ_FAILED);
        }
    }
}
