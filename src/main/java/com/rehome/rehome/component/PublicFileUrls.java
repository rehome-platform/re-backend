package com.rehome.rehome.component;

import com.rehome.rehome.util.SeedFiles;
import java.net.URI;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@Component
public class PublicFileUrls {
    private final String configuredBase;

    public PublicFileUrls(@Value("${app.storage.public-file-base-url:}") String configuredBase) {
        this.configuredBase = configuredBase == null ? "" : configuredBase.strip().replaceAll("/+$", "");
    }

    public String resolve(String value) {
        if (value == null) return null;
        URI uri;
        try { uri = URI.create(value); }
        catch (IllegalArgumentException failure) { return value; }
        boolean local = uri.getHost() != null && ("localhost".equalsIgnoreCase(uri.getHost())
                || "127.0.0.1".equals(uri.getHost()) || "[::1]".equals(uri.getHost()));
        if ((uri.isAbsolute() || uri.getHost() != null) && !local) return value;
        String path = uri.getRawPath();
        if (path == null || !path.startsWith("/files/")) return value;
        path = SeedFiles.canonicalPath(path);
        String suffix = path.substring("/files".length());
        if (uri.getRawQuery() != null) suffix += "?" + uri.getRawQuery();
        if (uri.getRawFragment() != null) suffix += "#" + uri.getRawFragment();
        if (!configuredBase.isBlank()) return configuredBase + suffix;
        if (RequestContextHolder.getRequestAttributes() == null) return "/files" + suffix;
        return ServletUriComponentsBuilder.fromCurrentContextPath().build().toUriString() + "/files" + suffix;
    }
}
