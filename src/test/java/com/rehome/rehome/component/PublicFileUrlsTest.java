package com.rehome.rehome.component;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class PublicFileUrlsTest {
    @Test void configuredPublicBaseAndLegacySeedAliasesAreSupported() {
        var urls = new PublicFileUrls("https://be.example.com/files/");
        assertThat(urls.resolve("http://localhost:8080/files/products/seed-tryon-top.png"))
                .isEqualTo("https://be.example.com/files/seed/tryon/top.png");
        assertThat(urls.resolve("/files/uploads/a.png?download=true"))
                .isEqualTo("https://be.example.com/files/uploads/a.png?download=true");
    }

    @Test void externalImagesAndLegalDownloadLinksStayIntact() {
        var urls = new PublicFileUrls("");
        for (String input : new String[]{null, "Áo sơ mi", "https://cdn.example.com/photo.png",
                "//cdn.example.com/files/photo.png", "/api/organizations/123/legal-files/cccd-front"}) {
            assertThat(urls.resolve(input)).isEqualTo(input);
        }
    }
}
