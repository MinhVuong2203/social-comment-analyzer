package com.social.backend.service;

import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@Service
public class ThreadsOAuthService {

    @Value("${threads.thread_app_id}")
    private String threadId;

    @Value("${threads.thread-secret}")
    private String threadSecret;

    @Value("${threads.redirect-uri}")
    private String redirectUri;

    private final RestTemplate restTemplate = new RestTemplate();
    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * Tạo URL đăng nhập Threads
     */
    public String buildAuthorizationUrl() {

        String state = UUID.randomUUID().toString();

        String scope = "threads_basic,threads_read_replies,threads_manage_replies";

        String url = "https://threads.net/oauth/authorize"
                + "?client_id=" + threadId
                + "&redirect_uri=" + encode(redirectUri)
                + "&scope=" + scope
                + "&response_type=code"
                + "&state=" + state;

        System.out.println("==============================");
        System.out.println("THREADS APP ID LENGTH: "
                + (threadId == null ? "NULL" : threadId.length()));

        System.out.println("THREADS APP ID: "
                + threadId);

        System.out.println("REDIRECT URI: "
                + redirectUri);

        System.out.println("OAUTH URL:");
        System.out.println(url);
        System.out.println("==============================");

        return url;
    }

    /**
     * Đổi authorization code -> access token
     */
    public JsonNode exchangeCodeForToken(String code) throws Exception {

        String url = "https://graph.threads.net/oauth/access_token";

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);

        MultiValueMap<String, String> body = new LinkedMultiValueMap<>();

        body.add("client_id", threadId);
        body.add("client_secret", threadSecret);
        body.add("code", code);
        body.add("grant_type", "authorization_code");
        body.add("redirect_uri", redirectUri);

        HttpEntity<MultiValueMap<String, String>> request =
                new HttpEntity<>(body, headers);

        ResponseEntity<String> response =
                restTemplate.exchange(
                        url,
                        HttpMethod.POST,
                        request,
                        String.class
                );

        System.out.println("TOKEN RESPONSE:");
        System.out.println(response.getBody());

        return objectMapper.readTree(response.getBody());
    }

    /**
     * Lấy thông tin tài khoản Threads
     */
    public JsonNode getMe(String accessToken) throws Exception {

        String url =
                "https://graph.threads.net/me"
                        + "?fields=id,username,name,threads_profile_picture_url"
                        + "&access_token=" + encode(accessToken);

        ResponseEntity<String> response =
                restTemplate.getForEntity(
                        url,
                        String.class
                );

        System.out.println("ME RESPONSE:");
        System.out.println(response.getBody());

        return objectMapper.readTree(
                response.getBody()
        );
    }

    private String encode(String value) {
        return java.net.URLEncoder.encode(
                value,
                java.nio.charset.StandardCharsets.UTF_8
        );
    }

    /**
     * Lấy danh sách bài viết của người dùng
     */
    public JsonNode getUserPosts(String accessToken) {

        String url =
                "https://graph.threads.net/me/threads"
                + "?fields=id,username,text,media_type,permalink,timestamp"
                + "&access_token=" + accessToken;

        String response =
                restTemplate.getForObject(
                        url,
                        String.class
                );

        try {
            return objectMapper.readTree(response);
        } catch (Exception e) {
            throw new RuntimeException(
                    "Không thể parse Threads posts",
                    e
            );
        }
    }

    /**
     * Lấy toàn bộ cây thảo luận (Bình luận cấp 1 + Tất cả reply con ở mọi cấp độ)
     * sử dụng endpoint chính thức GET /{media-id}/conversation của Meta Threads Graph API.
     */
    public JsonNode getPostConversation(String postId, String accessToken) {
        String url = "https://graph.threads.net/v1.0/"
                + postId
                + "/conversation"
                + "?fields=id,username,text,timestamp,permalink,has_replies,root_post,replied_to,is_reply,profile_picture_url,hide_status"
                + "&reverse=false"
                + "&access_token=" + accessToken;

        try {
            String response = restTemplate.getForObject(url, String.class);
            if (response != null && !response.isBlank()) {
                JsonNode root = objectMapper.readTree(response);
                if (root != null && root.has("data")) {
                    return root;
                }
            }
        } catch (Exception e) {
            System.err.println("Không thể gọi /{postId}/conversation: " + e.getMessage() + " -> Sẽ fallback sang /{postId}/replies");
        }
        return null;
    }

    static Boolean getReplyHiddenStatus(JsonNode reply) {
        return switch (reply.path("hide_status").asText()) {
            case "HIDDEN" -> true;
            case "NOT_HUSHED", "UNHUSHED" -> false;
            default -> null;
        };
    }

    public void setReplyHidden(String commentId, String accessToken, boolean hidden) {
        String url = "https://graph.threads.com/v1.0/{commentId}/manage_reply";
        MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
        body.add("hide", Boolean.toString(hidden));
        body.add("access_token", accessToken);

        try {
            String response = restTemplate.postForObject(url, body, String.class, commentId);
            if (response != null && !response.isBlank()
                    && objectMapper.readTree(response).path("success").asBoolean(false)) {
                return;
            }
        } catch (HttpStatusCodeException e) {
            int threadsCode = getThreadsErrorCode(e);
            if (e.getStatusCode().value() == 401 || threadsCode == 190) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Phiên Threads đã hết hạn. Vui lòng đăng nhập lại.");
            }
            if (e.getStatusCode().value() == 403 || threadsCode == 10 || threadsCode == 200) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Vui lòng đăng nhập lại và cấp quyền quản lý bình luận trên Threads.");
            }
        } catch (RestClientException | JsonProcessingException e) {
            // Chỉ trả thông báo chung khi Threads không xác nhận thay đổi.
        }
        throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Threads chưa xác nhận thay đổi. Vui lòng đồng bộ và thử lại.");
    }

    private int getThreadsErrorCode(HttpStatusCodeException exception) {
        try {
            return objectMapper.readTree(exception.getResponseBodyAsString()).path("error").path("code").asInt();
        } catch (JsonProcessingException e) {
            return 0;
        }
    }

    /**
     * Lấy danh sách bình luận cấp 1 trực tiếp của bài viết (Fallback)
     */
    public JsonNode getPostReplies(
            String postId,
            String accessToken
    ) {

        String url =
                "https://graph.threads.net/"
                + postId
                + "/replies"
                + "?fields=id,username,text,timestamp,replied_to,is_reply,profile_picture_url,hide_status"
                + "&access_token=" + accessToken;

        String response =
                restTemplate.getForObject(
                        url,
                        String.class
                );

        try {
            return objectMapper.readTree(response);
        } catch (Exception e) {
            throw new RuntimeException(
                    "Không thể parse Threads replies",
                    e
            );
        }
    }

}
