package com.rehome.rehome.service;

import com.rehome.rehome.component.AuditLogger;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.enums.Role;
import com.rehome.rehome.repository.AccountRepository;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AccountBanSuggestionServiceTest {
    @Mock AccountRepository accounts; @Mock AuditLogger audit;
    @InjectMocks AccountBanSuggestionService service;
    Account admin,target;
    @BeforeEach void setup() {
        admin=Account.builder().id(UUID.randomUUID()).role(Role.ADMIN).build();
        target=Account.builder().id(UUID.randomUUID()).role(Role.ORGANIZATION).build();
    }
    @Test void dismissPersistsAcrossSubsequentReadsAndIsIdempotent() {
        when(accounts.findByIdForUpdate(target.getId())).thenReturn(Optional.of(target));
        when(accounts.findById(target.getId())).thenReturn(Optional.of(target));
        var first=service.dismiss(admin,target.getId());
        assertThat(first.dismissed()).isTrue();assertThat(first.dismissedBy()).isEqualTo(admin.getId());
        assertThat(service.get(admin,target.getId())).isEqualTo(first);
        assertThat(service.dismiss(admin,target.getId())).isEqualTo(first);
        verify(accounts,times(1)).save(target);
        verify(audit,times(1)).logOperation(admin,"DISMISS_BAN_SUGGESTION","ACCOUNT",target.getId(),"DISMISSED");
    }
    @Test void moderatorCanDismissOnlyOrganizationSuggestions() {
        admin.setRole(Role.MODERATOR);target.setRole(Role.MEMBER);
        when(accounts.findByIdForUpdate(target.getId())).thenReturn(Optional.of(target));
        assertThatThrownBy(()->service.dismiss(admin,target.getId()))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        verify(accounts,never()).save(any());verifyNoInteractions(audit);
    }
    @Test void adminTargetCannotBeDismissed() {
        target.setRole(Role.ADMIN);
        when(accounts.findByIdForUpdate(target.getId())).thenReturn(Optional.of(target));
        assertThatThrownBy(()->service.dismiss(admin,target.getId()))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
    }
    @Test void untouchedAccountHasNoDismissal() {
        when(accounts.findById(target.getId())).thenReturn(Optional.of(target));
        assertThat(service.get(admin,target.getId()).dismissed()).isFalse();
        verifyNoInteractions(audit);
    }
}
