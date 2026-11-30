package com.rehome.rehome.serviceImpl;

import com.cloudinary.Cloudinary;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.auth.OrganizationProfile;
import com.rehome.rehome.entity.auth.OrganizationRepresentative;
import com.rehome.rehome.entity.enums.LegalFileKind;
import com.rehome.rehome.entity.enums.Role;
import com.rehome.rehome.repository.OrganizationProfileRepository;
import com.rehome.rehome.service.FileStorageService;
import java.io.ByteArrayInputStream;
import java.util.Optional;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class SeedFileStorageTest {
    @ParameterizedTest @ValueSource(booleans = {false, true})
    void privateDemoDocumentsCanBeDownloadedThroughTheAuthorizedServiceWithEitherStorageProvider(boolean cloud) throws Exception {
        FileStorageService storage = cloud
                ? new CloudinaryFileStorageServiceImpl(mock(Cloudinary.class))
                : new LocalFileStorageServiceImpl("target/be-revision-20261130/no-uploads", "https://demo-be.azurewebsites.net/files");
        var profiles = mock(OrganizationProfileRepository.class);
        UUID orgId = UUID.randomUUID();
        var profile = OrganizationProfile.builder().accountId(orgId)
                .representative(new OrganizationRepresentative("Demo", "Demo", "Demo",
                        "/files/organization-documents/demo-cccd-front.jpg",
                        "/files/organization-documents/demo-cccd-back.jpg")).build();
        when(profiles.findById(orgId)).thenReturn(Optional.of(profile));
        var service = new OrganizationLegalFileServiceImpl(profiles, storage);

        var download = service.download(Account.builder().id(UUID.randomUUID()).role(Role.MODERATOR).build(),
                orgId, LegalFileKind.CCCD_FRONT, null);

        assertThat(download.contentType()).isEqualTo("image/jpeg");
        assertThat(ImageIO.read(new ByteArrayInputStream(download.content()))).isNotNull();
    }
}
