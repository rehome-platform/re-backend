package com.rehome.rehome.service;
import com.rehome.rehome.component.AuditLogger;
import com.rehome.rehome.dto.response.BanSuggestionStateResponse;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.enums.Role;
import com.rehome.rehome.exception.AppException;
import com.rehome.rehome.exception.ErrorCode;
import com.rehome.rehome.repository.AccountRepository;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service @RequiredArgsConstructor
public class AccountBanSuggestionService {
    private final AccountRepository accounts;
    private final AuditLogger audit;
    @Transactional(readOnly = true)
    public BanSuggestionStateResponse get(Account actor, UUID accountId) {
        Account target = accounts.findById(accountId).orElseThrow(() -> new AppException(ErrorCode.ACCOUNT_NOT_FOUND));
        requireAccess(actor, target);
        return response(target);
    }
    @Transactional
    public BanSuggestionStateResponse dismiss(Account actor, UUID accountId) {
        Account target = accounts.findByIdForUpdate(accountId)
                .orElseThrow(() -> new AppException(ErrorCode.ACCOUNT_NOT_FOUND));
        requireAccess(actor, target);
        if (target.getBanSuggestionDismissedAt() == null) {
            target.setBanSuggestionDismissedAt(Instant.now());
            target.setBanSuggestionDismissedBy(actor.getId());
            accounts.save(target);
            audit.logOperation(actor, "DISMISS_BAN_SUGGESTION", "ACCOUNT", accountId, "DISMISSED");
        }
        return response(target);
    }
    private void requireAccess(Account actor, Account target) {
        if (actor == null || target.getRole() == Role.ADMIN
                || (actor.getRole() != Role.ADMIN
                    && !(actor.getRole() == Role.MODERATOR && target.getRole() == Role.ORGANIZATION))) {
            throw new AccessDeniedException("Bạn không có quyền xử lý đề xuất khóa tài khoản này.");
        }
    }
    private BanSuggestionStateResponse response(Account target) {
        return new BanSuggestionStateResponse(target.getId(), target.getBanSuggestionDismissedAt() != null,
                target.getBanSuggestionDismissedAt(), target.getBanSuggestionDismissedBy());
    }
}
