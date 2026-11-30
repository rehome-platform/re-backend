package com.rehome.rehome.service;

import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.auth.MemberProfile;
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
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ContentReviewDetailServiceTest {
    private final CommunityPostRepository posts = mock(CommunityPostRepository.class);
    private final PostCommentRepository comments = mock(PostCommentRepository.class);
    private final CommunityPostPhotoRepository photos = mock(CommunityPostPhotoRepository.class);
    private final MemberProfileRepository members = mock(MemberProfileRepository.class);
    private final OrganizationProfileRepository organizations = mock(OrganizationProfileRepository.class);
    private final ContentModerationService moderation = mock(ContentModerationService.class);
    private final ContentReviewDetailService service = new ContentReviewDetailService(
            posts, comments, photos, members, organizations, moderation);

    private CommunityPost pendingPost(UUID orgId) {
        var account = Account.builder().id(orgId).email("org@example.com").role(Role.ORGANIZATION).build();
        var org = new OrganizationProfile();
        org.setAccountId(orgId);
        org.setAccount(account);
        org.setDisplayName("Tổ chức A");
        return CommunityPost.builder().id(UUID.randomUUID()).organization(org).content("bài có từ xấu")
                .status(ContentStatus.PENDING_REVIEW).reviewStatus(ContentReviewStatus.PENDING_REVIEW)
                .version(2).build();
    }

    @Test
    void pendingPostDetailIncludesHiddenContentAuthorPhotosAndMask() {
        var post = pendingPost(UUID.randomUUID());
        when(posts.findById(post.getId())).thenReturn(Optional.of(post));
        when(photos.findByPost_Id(post.getId())).thenReturn(List.of(
                CommunityPostPhoto.builder().post(post).imageUrl("http://img/1.png").build()));
        when(moderation.mask("bài có từ xấu"))
                .thenReturn(new ContentModerationService.MaskResult("bài có từ ***", ViolationWordAction.AUTO_FLAG));

        var detail = service.detail(ContentReviewService.Kind.POST, post.getId());

        assertEquals("bài có từ xấu", detail.content());
        assertEquals("bài có từ ***", detail.maskedContent());
        assertEquals(ViolationWordAction.AUTO_FLAG, detail.moderationAction());
        assertEquals(ContentStatus.PENDING_REVIEW, detail.status());
        assertEquals("Tổ chức A", detail.author().displayName());
        assertEquals(List.of("http://img/1.png"), detail.photoUrls());
        assertEquals(2, detail.version());
    }

    @Test
    void pendingCommentDetailIncludesPostContextAndParent() {
        var post = pendingPost(UUID.randomUUID());
        post.setStatus(ContentStatus.VISIBLE);
        var authorId = UUID.randomUUID();
        var author = Account.builder().id(authorId).email("m@example.com").role(Role.MEMBER).build();
        var parent = PostComment.builder().id(UUID.randomUUID()).post(post).author(author).content("gốc")
                .status(ContentStatus.VISIBLE).build();
        var comment = PostComment.builder().id(UUID.randomUUID()).post(post).author(author).parent(parent)
                .content("bình luận xấu").status(ContentStatus.PENDING_REVIEW)
                .reviewStatus(ContentReviewStatus.PENDING_REVIEW).version(5).build();
        when(comments.findById(comment.getId())).thenReturn(Optional.of(comment));
        var profile = new MemberProfile();
        profile.setFullName("Nguyễn Văn A");
        when(members.findByAccountId(authorId)).thenReturn(Optional.of(profile));
        when(moderation.mask("bình luận xấu"))
                .thenReturn(new ContentModerationService.MaskResult("bình luận ***", ViolationWordAction.NOTIFY_ADMIN));

        var detail = service.detail(ContentReviewService.Kind.COMMENT, comment.getId());

        assertEquals("bình luận xấu", detail.content());
        assertEquals("Nguyễn Văn A", detail.author().displayName());
        assertEquals("bài có từ xấu", detail.post().content());
        assertEquals("gốc", detail.parent().content());
        assertEquals(5, detail.version());
    }

    @Test
    void missingContentIsNotFound() {
        var id = UUID.randomUUID();
        when(posts.findById(id)).thenReturn(Optional.empty());
        when(comments.findById(id)).thenReturn(Optional.empty());
        assertThrows(IllegalArgumentException.class, () -> service.detail(ContentReviewService.Kind.POST, id));
        assertThrows(IllegalArgumentException.class, () -> service.detail(ContentReviewService.Kind.COMMENT, id));
    }
}
