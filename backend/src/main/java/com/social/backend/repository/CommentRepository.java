package com.social.backend.repository;

import com.social.backend.entity.Comment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface CommentRepository extends JpaRepository<Comment, Long> {
    Optional<Comment> findByThreadsCommentId(String threadsCommentId);
    List<Comment> findByThreadsPostIdOrderByCreatedAtDesc(String threadsPostId);
    long countByThreadsPostId(String threadsPostId);

    interface PostCommentCount {
        String getPostId();
        Long getTotalReplies();
    }

    @Query("""
        SELECT c.threadsPostId AS postId,
               COUNT(c) AS totalReplies
        FROM Comment c
        WHERE c.threadsPostId IN :postIds
        GROUP BY c.threadsPostId
    """)
    List<PostCommentCount> countGroupedByPostIds(@Param("postIds") Collection<String> postIds);
}
