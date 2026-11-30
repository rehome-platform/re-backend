package com.rehome.rehome.util;

import java.io.ByteArrayInputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;

class SeedFilesTest {
    @Test void garmentFixturesAreInTheJarAndLoadUnderBothStorageProvidersAndOldUrls() throws Exception {
        byte[] top = SeedFiles.load("http://localhost:8080/files/products/seed-tryon-top.png").orElseThrow();
        assertThat(ImageIO.read(new ByteArrayInputStream(top))).isNotNull();
        assertThat(SeedFiles.load("https://example.azurewebsites.net/files/seed/tryon/top.png").orElseThrow()).isEqualTo(top);
        assertThat(ImageIO.read(new ByteArrayInputStream(SeedFiles.load("/files/seed/tryon/bottom.png").orElseThrow()))).isNotNull();
    }

    @Test void legalAttachmentsHaveRealBytesForTheProtectedDownloadService() throws Exception {
        assertThat(ImageIO.read(new ByteArrayInputStream(SeedFiles.load("/files/organization-documents/demo-cccd-front.jpg").orElseThrow()))).isNotNull();
        assertThat(ImageIO.read(new ByteArrayInputStream(SeedFiles.load("/files/organization-documents/demo-cccd-back.jpg").orElseThrow()))).isNotNull();
        byte[] pdf = SeedFiles.load("http://localhost:8080/files/organization-documents/f6a1b2c3-0001-4a00-8000-000000000003.pdf").orElseThrow();
        assertThat(new String(pdf, 0, 5, java.nio.charset.StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
    }

    @Test void noArbitraryLocalOrRemoteFileIsRead() {
        for (String url : new String[]{null, "data:text/plain,secret", "file:///etc/passwd", "/files/seed/../application.yml",
                "https://internal.example/secret", "/files/products/unknown.png"}) {
            assertThat(SeedFiles.load(url)).isEmpty();
        }
    }
}
