package com.social.backend.service;

import com.social.backend.entity.Comment;
import com.social.backend.entity.Post;
import com.social.backend.repository.CommentRepository;
import com.social.backend.repository.PostRepository;
import com.social.backend.repository.PredictionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ThreadsCommentVisibilityTest {

    @Mock
    private ThreadsOAuthService threadsOAuthService;

    @Mock
    private PostRepository postRepository;

    @Mock
    private CommentRepository commentRepository;

    @Mock
    private PredictionRepository predictionRepository;

    @InjectMocks
    private ThreadsPostService threadsPostService;

    @Test
    void ownerCanHideAndUnhideATopLevelComment() {
        Comment comment = stubOwnedComment(null);

        threadsPostService.setCommentHidden("p1", "c1", "owner", "token", true);
        assertTrue(comment.getHiddenOnThreads());
        verify(threadsOAuthService).setReplyHidden("c1", "token", true);

        threadsPostService.setCommentHidden("p1", "c1", "owner", "token", false);
        assertFalse(comment.getHiddenOnThreads());
        verify(threadsOAuthService).setReplyHidden("c1", "token", false);
    }

    @Test
    void rejectsRequestsWithoutAThreadsSession() {
        var error = assertThrows(ResponseStatusException.class,
                () -> threadsPostService.setCommentHidden("p1", "c1", "owner", null, true));

        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatusCode());
        verifyNoInteractions(threadsOAuthService, postRepository, commentRepository);
    }

    @Test
    void anotherUserCannotModerateThePost() {
        stubOwnedPost();

        var error = assertThrows(ResponseStatusException.class,
                () -> threadsPostService.setCommentHidden("p1", "c1", "other", "token", true));

        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
        verifyNoInteractions(threadsOAuthService, commentRepository);
    }

    @Test
    void cannotModerateACommentOutsideThePost() {
        stubOwnedPost();
        when(commentRepository.findByThreadsCommentId("c1"))
                .thenReturn(Optional.of(Comment.builder().threadsPostId("other-post").build()));

        var error = assertThrows(ResponseStatusException.class,
                () -> threadsPostService.setCommentHidden("p1", "c1", "owner", "token", true));

        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
        verifyNoInteractions(threadsOAuthService);
    }

    @Test
    void cannotModerateANestedReplyDirectly() {
        stubOwnedComment("parent");

        var error = assertThrows(ResponseStatusException.class,
                () -> threadsPostService.setCommentHidden("p1", "c1", "owner", "token", true));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verifyNoInteractions(threadsOAuthService);
    }

    @Test
    void keepsStoredVisibilityWhenThreadsRejectsTheChange() {
        Comment comment = stubOwnedComment(null);
        doThrow(new ResponseStatusException(HttpStatus.BAD_GATEWAY))
                .when(threadsOAuthService).setReplyHidden("c1", "token", true);

        assertThrows(ResponseStatusException.class,
                () -> threadsPostService.setCommentHidden("p1", "c1", "owner", "token", true));

        assertFalse(comment.getHiddenOnThreads());
    }

    private void stubOwnedPost() {
        when(postRepository.findForUpdateByThreadsPostId("p1"))
                .thenReturn(Optional.of(Post.builder().threadsUserId("owner").build()));
    }

    private Comment stubOwnedComment(String parentId) {
        stubOwnedPost();
        Comment comment = Comment.builder().threadsPostId("p1").parentId(parentId).hiddenOnThreads(false).build();
        when(commentRepository.findByThreadsCommentId("c1")).thenReturn(Optional.of(comment));
        return comment;
    }
}
