package com.social.backend.service;

import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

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

    @Value("${threads.graph-base-url:https://graph.threads.net}")
    private String graphBaseUrl = "https://graph.threads.net";

    private final RestTemplate restTemplate = new RestTemplate();
    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * Tạo URL đăng nhập Threads
     */
    public String buildAuthorizationUrl() {

        String state = UUID.randomUUID().toString();

        String scope = "threads_basic,threads_read_replies";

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

        String url = graphBaseUrl + "/oauth/access_token";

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
                graphBaseUrl + "/me"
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
                graphBaseUrl + "/me/threads"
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
        String url = graphBaseUrl + "/v1.0/"
                + postId
                + "/conversation"
                + "?fields=id,username,text,timestamp,permalink,has_replies,root_post,replied_to,is_reply,profile_picture_url"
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

    /**
     * Lấy danh sách bình luận cấp 1 trực tiếp của bài viết (Fallback)
     */
    public JsonNode getPostReplies(
            String postId,
            String accessToken
    ) {

        String url =
                graphBaseUrl + "/"
                + postId
                + "/replies"
                + "?fields=id,username,text,timestamp,replied_to,is_reply,profile_picture_url"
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
