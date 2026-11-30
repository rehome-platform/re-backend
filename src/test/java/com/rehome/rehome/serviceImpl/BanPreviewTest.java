package com.rehome.rehome.serviceImpl;

import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.enums.AccountStatus;
import com.rehome.rehome.entity.enums.Role;
import com.rehome.rehome.repository.AccountRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BanPreviewTest {
    @Mock AccountRepository accountRepository;
    @InjectMocks AccountAdminServiceImpl service;

    @Test void previewIsReadOnlyAndExplainsTheActualOrganizationBanEffects() {
        var admin = Account.builder().id(UUID.randomUUID()).role(Role.ADMIN).build();
        var target = Account.builder().id(UUID.randomUUID()).role(Role.ORGANIZATION).status(AccountStatus.ACTIVE).build();
        when(accountRepository.findById(target.getId())).thenReturn(Optional.of(target));
        var response = service.banPreview(admin, target.getId());
        assertThat(response.canBan()).isTrue();
        assertThat(response.effects()).hasSize(3);
        assertThat(target.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        verify(accountRepository).findById(target.getId());
        verifyNoMoreInteractions(accountRepository);
    }

    @Test void adminAndAlreadyBannedAccountsCannotBeBannedAgain() {
        var admin = Account.builder().id(UUID.randomUUID()).role(Role.ADMIN).build();
        when(accountRepository.findById(admin.getId())).thenReturn(Optional.of(admin));
        assertThat(service.banPreview(admin, admin.getId()).canBan()).isFalse();
        var banned = Account.builder().id(UUID.randomUUID()).role(Role.MEMBER).status(AccountStatus.BANNED).build();
        when(accountRepository.findById(banned.getId())).thenReturn(Optional.of(banned));
        assertThat(service.banPreview(admin, banned.getId()).canBan()).isFalse();
    }
}
