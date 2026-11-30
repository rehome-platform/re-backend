package com.rehome.rehome.service;

import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.auth.OrganizationProfile;
import com.rehome.rehome.entity.enums.ContentReviewStatus;
import com.rehome.rehome.entity.enums.ContentStatus;
import com.rehome.rehome.entity.enums.Role;
import com.rehome.rehome.entity.enums.ViolationWordAction;
import com.rehome.rehome.entity.marketplace.CommunityPost;
import com.rehome.rehome.entity.marketplace.CommunityPostPhoto;
import com.rehome.rehome.entity.marketplace.PostComment;
import com.rehome.rehome.repository.CommunityPostPhotoRepository;
import com.rehome.rehome.repository.CommunityPostRepository;
import com.rehome.rehome.repository.MemberProfileRepository;
import com.rehome.rehome.repository.OrganizationProfileRepository;
import com.rehome.rehome.repository.PostCommentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Cho Admin/Moderator xem đầy đủ một bài viết / bình luận bị ẩn do chứa từ vi phạm.
 * Các API công khai ({@code /posts/**}) vẫn ẩn nội dung này với người ngoài tác giả.
 */
@Service
@RequiredArgsConstructor
public class ContentReviewDetailService {
    private final CommunityPostRepository posts;
    private final PostCommentRepository comments;
    private final CommunityPostPhotoRepository photos;
    private final MemberProfileRepository members;
    private final OrganizationProfileRepository organizations;
    private final ContentModerationService moderation;

    public record Author(UUID id, String type, String displayName, String avatarUrl, String email) {}

    public record PostContext(UUID id, String content, ContentStatus status, String organizationName) {}

    public record ParentComment(UUID id, String content, ContentStatus status) {}

    /**
     * @param maskedContent nội dung đã che các từ vi phạm bằng '*' (cùng độ dài với content) để FE tô nổi bật.
     * @param moderationAction mức xử lý nghiêm trọng nhất của các từ khớp; null nếu hiện không còn từ nào khớp.
     */
    public record Detail(ContentReviewService.Kind kind, UUID id, ContentStatus status,
                         ContentReviewStatus reviewStatus, long version, String content, String maskedContent,
                         ViolationWordAction moderationAction, String reviewReason, Instant createdAt,
                         Instant reviewedAt, Author author, List<String> photoUrls, String campaignTitle,
                         PostContext post, ParentComment parent) {}

    @Transactional(readOnly = true)
    public Detail detail(ContentReviewService.Kind kind, UUID id) {
        return switch (kind) {
            case POST -> postDetail(id);
            case COMMENT -> commentDetail(id);
        };
    }

    private Detail postDetail(UUID id) {
        CommunityPost post = posts.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy bài viết."));
        OrganizationProfile organization = post.getOrganization();
        Account account = organization.getAccount();
        var mask = moderation.mask(post.getContent());
        List<String> photoUrls = photos.findByPost_Id(id).stream().map(CommunityPostPhoto::getImageUrl).toList();
        return new Detail(ContentReviewService.Kind.POST, post.getId(), post.getStatus(), post.getReviewStatus(),
                post.getVersion(), post.getContent(), mask.text(), mask.action(), post.getReviewReason(),
                post.getCreatedAt(), post.getReviewedAt(),
                new Author(organization.getAccountId(), Role.ORGANIZATION.name(), organization.getDisplayName(),
                        organization.getLogoUrl(), account == null ? null : account.getEmail()),
                photoUrls, post.getCampaign() == null ? null : post.getCampaign().getTitle(), null, null);
    }

    private Detail commentDetail(UUID id) {
        PostComment comment = comments.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy bình luận."));
        CommunityPost post = comment.getPost();
        PostComment parent = comment.getParent();
        var mask = moderation.mask(comment.getContent());
        return new Detail(ContentReviewService.Kind.COMMENT, comment.getId(), comment.getStatus(),
                comment.getReviewStatus(), comment.getVersion(), comment.getContent(), mask.text(), mask.action(),
                comment.getReviewReason(), comment.getCreatedAt(), comment.getReviewedAt(),
                commentAuthor(comment.getAuthor()), List.of(), null,
                new PostContext(post.getId(), post.getContent(), post.getStatus(),
                        post.getOrganization() == null ? null : post.getOrganization().getDisplayName()),
                parent == null ? null : new ParentComment(parent.getId(), parent.getContent(), parent.getStatus()));
    }

    private Author commentAuthor(Account author) {
        if (author.getRole() == Role.MEMBER) {
            var profile = members.findByAccountId(author.getId()).orElse(null);
            return new Author(author.getId(), Role.MEMBER.name(), profile == null ? null : profile.getFullName(),
                    profile == null ? null : profile.getAvatarUrl(), author.getEmail());
        }
        OrganizationProfile organization = author.getRole() == Role.ORGANIZATION
                ? organizations.findById(author.getId()).orElse(null) : null;
        return new Author(author.getId(), author.getRole().name(), organization == null ? null : organization.getDisplayName(),
                organization == null ? null : organization.getLogoUrl(), author.getEmail());
    }
}
