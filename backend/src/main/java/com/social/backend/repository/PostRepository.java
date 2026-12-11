package com.social.backend.repository;

import com.social.backend.entity.Post;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PostRepository extends JpaRepository<Post, Long> {
    Optional<Post> findByThreadsPostId(String threadsPostId);

    // Giữ thứ tự giữa đọc trạng thái từ Threads và thao tác ẩn/hiện trên cùng bài viết.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Post> findForUpdateByThreadsPostId(String threadsPostId);

    List<Post> findByThreadsUserIdOrderByCreatedAtDesc(String threadsUserId);
    long countByThreadsUserId(String threadsUserId);
}
