package com.social.backend.integration;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.social.backend.entity.Admin;
import com.social.backend.entity.Comment;
import com.social.backend.entity.Post;
import com.social.backend.entity.Prediction;
import com.social.backend.entity.User;
import com.social.backend.repository.AdminRepository;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfSystemProperty;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.RouterFunctions;
import org.springframework.web.servlet.function.ServerResponse;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.address=127.0.0.1",
        "server.error.include-message=always",
        "app.frontend.url=http://localhost:5173",
        "spring.datasource.url=jdbc:h2:mem:sca_postman;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password="
})
@Import(PostmanExcelIntegrationTest.SessionFixtureConfig.class)
@EnabledIfSystemProperty(named = "postman.excel", matches = "true")
class PostmanExcelIntegrationTest extends BaseIntegrationTest {
    private static final String FRONTEND = "http://localhost:5173";
    private static final String DEPLOYED_AI_URL = "https://social-comment-analyzer.vercel.app";
    private static final String LOCAL_AI_KEY = "test_ai_api_key";
    private static final String ADMIN = "excel_admin";
    private static final String REUSED_CASES_ADMIN = "excel_reused_cases_admin";
    private static final String PASSWORD = "excel-fixture-password";
    private static final String ADMIN_HEADER_KEY = UUID.randomUUID().toString();
    private static final String EXISTING = "excel_existing";
    private static final String NEW = "excel_new";
    private static final String OFFLINE = "excel_offline";
    private static final String BLOCKED = "excel_blocked";
    private static final String LOCKED_DURING_SESSION = "excel_live_block";
    private static final String EXISTING_USERNAME = "excel_updated_name";
    private static final String STAMP = "2026-01-02T09:00:00+0000";
    private static final Set<String> EXCLUDED_CASES = Set.of("J2", "Z3", "Z4", "Z5");
    private static final List<String> REUSED_CASES = List.of(
            "C1", "C2", "C3", "C4", "C5", "C6", "D1", "D4", "D10",
            "E1", "E4", "E5", "E6", "F1", "F2", "F3", "F4", "F5", "F6", "F7", "F8",
            "B1", "H1", "H2", "H3", "H6", "H9", "K1", "K2", "K5", "K7",
            "ID-002", "ID-003", "ID-004", "ID-015", "ID-018", "ID-040", "ID-042",
            "TC-AI-003", "TC-AI-004", "TC-AI-005", "TC-AI-008", "TC-AI-009");

    @LocalServerPort
    private int port;
    @Autowired
    private AdminRepository adminRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;

    @DynamicPropertySource
    static void adminFixtures(DynamicPropertyRegistry registry) {
        registry.add("admin.internal-api-key", () -> ADMIN_HEADER_KEY);
        registry.add("admin.username", () -> ADMIN);
        registry.add("admin.password", () -> PASSWORD);
    }

    @Test
    @DisabledIfSystemProperty(named = "postman.ci", matches = "true")
    @DisabledIfSystemProperty(named = "postman.desktop", matches = "true")
    void runExcelCollectionWithSelectedAiService() throws Exception {
        boolean fullCollection = Boolean.getBoolean("postman.full");
        String aiUrl = System.getProperty("postman.ai.url", "http://127.0.0.1:8000").replaceFirst("/$", "");
        URI ai = URI.create(aiUrl);
        boolean useDeployedAi = DEPLOYED_AI_URL.equals(aiUrl);
        boolean useLocalAi = "http".equals(ai.getScheme())
                && ("127.0.0.1".equals(ai.getHost()) || "localhost".equals(ai.getHost()))
                && ai.getPort() > 0 && ai.getUserInfo() == null && ai.getPath().isEmpty()
                && ai.getQuery() == null && ai.getFragment() == null;
        assertTrue(useLocalAi || useDeployedAi, "postman.ai.url phải trỏ tới AI service cục bộ hoặc bản đã deploy.");
        String aiKey = LOCAL_AI_KEY;
        if (useDeployedAi) {
            String deployedAiKey = System.getenv("POSTMAN_AI_API_KEY");
            assertTrue(deployedAiKey != null && !deployedAiKey.isBlank(),
                    "Cần POSTMAN_AI_API_KEY để chạy các ca AI đã deploy.");
            aiKey = deployedAiKey.strip();
            assertTrue(aiKey.matches("[\\x21-\\x7E]+"),
                    "POSTMAN_AI_API_KEY chứa ký tự không hợp lệ. Chỉ nhập giá trị key, không kèm khoảng trắng hoặc ký tự định dạng.");
        }

        seedFixtures();
        if (fullCollection) {
            stubFullCollectionDependencies();
        }
        assertTrue(userRepository.findByThreadsUserId(NEW).isEmpty());
        assertTrue(postRepository.findByThreadsPostId("excel_synced").isEmpty());

        Map<String, String> variables = prepareFixtureVariables(fullCollection);
        variables.put("aiUrl", aiUrl);
        variables.put("aiApiKey", aiKey);
        variables.put("userCookie", loginFixture("existing_setup"));
        if (!fullCollection) {
            variables.put("adminCookie", fixtureSession("POST", "/api/admin/login", 200,
                    json(Map.of("username", REUSED_CASES_ADMIN, "password", PASSWORD))));
        }
        variables.put("fixtureAnalyzedPostCount", fullCollection ? "2" : "1");

        runNewman(variables, fullCollection, REUSED_CASES);

        User created = userRepository.findByThreadsUserId(NEW).orElseThrow();
        assertEquals(User.UserStatus.ACTIVE, created.getStatus());
        User updated = userRepository.findByThreadsUserId(EXISTING).orElseThrow();
        assertEquals(EXISTING_USERNAME, updated.getUsername());
        assertNotNull(updated.getLastLoginAt());
        assertNotNull(adminRepository.findByUsername(ADMIN).orElseThrow().getLastLoginAt());
        assertTrue(postRepository.findByThreadsPostId("excel_synced").isPresent());
        assertEquals(2, commentRepository.findByThreadsPostIdOrderByCreatedAtDesc("excel_conversation").size());
        assertEquals(1, commentRepository.findByThreadsPostIdOrderByCreatedAtDesc("excel_replies").size());
        assertEquals(2, predictionRepository.findByThreadsPostId("excel_analyze").size());
        assertEquals(fullCollection ? 2 : 1,
                analysisResultRepository.findByThreadsUserIdOrderByCreatedAtDesc(EXISTING).size());

        User unlocked = userRepository.findById(Long.valueOf(variables.get("userId"))).orElseThrow();
        assertEquals(User.UserStatus.ACTIVE, unlocked.getStatus());
        assertNull(unlocked.getBlockedUntil());
        assertNull(unlocked.getBlockReason());
    }

    @Test
    @EnabledIfSystemProperty(named = "postman.desktop", matches = "true")
    void serveFixtureForPostmanDesktop() throws Exception {
        seedFixtures();
        Map<String, String> variables = prepareFixtureVariables(false);
        Path directory = Files.createDirectories(Path.of("target", "postman-desktop"));
        Path environment = directory.resolve("Excel-API-Fixtures.postman_environment.json");
        writeEnvironment(environment, "Social Comment Analyzer - Excel Fixtures Local", variables);
        System.out.println("Postman Desktop fixture ready at " + baseUrl());
        System.out.println("Import environment: " + environment.toAbsolutePath());
        System.out.println("Run the Excel API fixture folder in Postman. Press Ctrl+C here when finished.");
        new CountDownLatch(1).await();
    }

    @Test
    @EnabledIfSystemProperty(named = "postman.ci", matches = "true")
    void runCiSmokeCollection() throws Exception {
        stubAiHealth();
        stubPositivePrediction();
        runNewman(Map.of("baseUrl", baseUrl()), false, List.of("A1", "A2", "C5", "D1", "D4", "E1"));
    }

    private void seedFixtures() {
        for (String username : new String[]{ADMIN, REUSED_CASES_ADMIN, "excel_blocked_admin", "o'brien"}) {
            String status = username.equals("excel_blocked_admin") ? "BLOCKED" : "ACTIVE";
            adminRepository.save(Admin.builder().username(username)
                    .passwordHash(passwordEncoder.encode(PASSWORD)).displayName(username)
                    .role("ADMIN").accountStatus(status).build());
        }

        user(EXISTING, User.Role.ADMIN);
        user(OFFLINE, User.Role.USER);
        user(LOCKED_DURING_SESSION, User.Role.USER);
        setBlocked(user(BLOCKED, User.Role.USER));
        oauth("new_user", NEW, "excel_first_login");
        oauth("existing_setup", EXISTING, EXISTING);
        oauth("existing_user", EXISTING, EXISTING_USERNAME);
        oauth("offline_user", OFFLINE, "excel_offline_user");
        oauth("blocked_user", BLOCKED, "excel_locked_user");
        oauth("live_block_user", LOCKED_DURING_SESSION, "excel_target_user");
        wireMockServer.stubFor(post(urlEqualTo("/oauth/access_token"))
                .withRequestBody(containing("code=fake_code_123")).willReturn(aResponse().withStatus(400)));

        wireMockServer.stubFor(get(urlPathEqualTo("/me/threads"))
                .withQueryParam("access_token", equalTo("token_" + EXISTING))
                .willReturn(okJson("""
                        {"data":[{"id":"excel_synced","text":"Bài viết đã đồng bộ","timestamp":"%s"}]}
                        """.formatted(STAMP))));
        wireMockServer.stubFor(get(urlPathEqualTo("/me/threads"))
                .withQueryParam("access_token", equalTo("token_" + OFFLINE)).willReturn(aResponse().withStatus(503)));

        for (String id : new String[]{"excel_saved", "excel_empty", "excel_conversation", "excel_cached",
                "excel_replies", "excel_analyze", "excel_never_analyzed", "excel_p*-1_xy"}) {
            postFixture(id, EXISTING);
        }
        postFixture("excel_foreign", OFFLINE);
        postFixture("excel_offline_cached", OFFLINE);
        commentWithPrediction("excel_saved", "excel_saved_parent", null);
        commentWithPrediction("excel_saved", "excel_saved_child", "excel_saved_parent");
        commentWithPrediction("excel_cached", "excel_cached_comment", null);
        commentWithPrediction("excel_p*-1_xy", "excel_export_comment", null);

        conversation("excel_saved", okJson("{\"data\":[]}"));
        conversation("excel_empty", okJson("{\"data\":[]}"));
        conversation("excel_p*-1_xy", okJson("{\"data\":[]}"));
        conversation("excel_conversation", okJson("""
                {"data":[
                  {"id":"excel_conversation_parent","text":"Bình luận cha","timestamp":"%s"},
                  {"id":"excel_conversation_child","text":"Bình luận con","timestamp":"%s","is_reply":true,
                   "replied_to":{"id":"excel_conversation_parent"}}
                ]}
                """.formatted(STAMP, STAMP)));
        conversation("excel_replies", aResponse().withStatus(503));
        conversation("excel_cached", aResponse().withStatus(503));
        wireMockServer.stubFor(get(urlPathEqualTo("/excel_replies/replies")).willReturn(okJson("""
                {"data":[{"id":"excel_fallback_reply","text":"Bình luận dự phòng","timestamp":"%s"}]}
                """.formatted(STAMP))));
        wireMockServer.stubFor(get(urlPathEqualTo("/excel_cached/replies")).willReturn(aResponse().withStatus(503)));
        conversation("excel_analyze", okJson("""
                {"data":[
                  {"id":"excel_analyze_one","text":"Bình luận tốt","timestamp":"%s"},
                  {"id":"excel_analyze_two","text":"Bình luận tích cực","timestamp":"%s"}
                ]}
                """.formatted(STAMP, STAMP)));

        wireMockServer.stubFor(post(urlEqualTo("/predict")).withRequestBody(matchingJsonPath("$.text",
                equalTo("excel_ai_unavailable"))).willReturn(aResponse().withStatus(503)));
        stubPositivePrediction();
        aiBatch("c1", "Bình luận rất tốt", "c2", "Đồ lừa đảo tệ hại", true);
        aiBatch("excel_analyze_one", "Bình luận tốt", "excel_analyze_two", "Bình luận tích cực", false);
    }

    private void stubPositivePrediction() {
        String positiveComment = "sẽ mãi ủng hộ anh ❤ video hay quá";
        wireMockServer.stubFor(post(urlEqualTo("/predict")).withRequestBody(matchingJsonPath("$.text",
                equalTo(positiveComment))).willReturn(okJson(prediction(null, positiveComment, false))));
    }

    private void stubAiHealth() {
        wireMockServer.stubFor(get(urlEqualTo("/health")).willReturn(okJson("""
                {"status":"healthy","models":{"toxicity":true,"hate_speech":true,"sentiment":true}}
                """)));
    }

    private void stubFullCollectionDependencies() {
        stubAiHealth();
        String toxicComment = "thằng này ngu như chó, cút đi";
        wireMockServer.stubFor(post(urlEqualTo("/predict"))
                .withRequestBody(matchingJsonPath("$.text", equalTo(toxicComment)))
                .willReturn(okJson(prediction(null, toxicComment, true))));
        String shorthandComment = "ko bít nói j, đc lắm nha mn";
        String normalized = prediction(null, shorthandComment, "không biết nói gì, được lắm nha mọi người", false);
        wireMockServer.stubFor(post(urlEqualTo("/predict"))
                .withRequestBody(matchingJsonPath("$.text", equalTo(shorthandComment)))
                .willReturn(okJson(normalized)));
        wireMockServer.stubFor(post(urlEqualTo("/predict/batch"))
                .withRequestBody(matchingJsonPath("$.comments[2].id", equalTo("c3")))
                .willReturn(okJson(batchResponse(
                        prediction("c1", "hay quá", false),
                        prediction("c2", "dở tệ", true),
                        prediction("c3", "bình thường", false)))));
        wireMockServer.stubFor(post(urlEqualTo("/predict/batch"))
                .withRequestBody(matchingJsonPath("$.comments[?(@.id == 'excel_saved_parent')]"))
                .withRequestBody(matchingJsonPath("$.comments[?(@.id == 'excel_saved_child')]"))
                .willReturn(okJson(batchResponse(
                        prediction("excel_saved_parent", "Bình luận mẫu", false),
                        prediction("excel_saved_child", "Bình luận mẫu", false)))));
        wireMockServer.stubFor(post(urlEqualTo("/v2/payment-requests")).willReturn(okJson("""
                {"code":"00","data":{"checkoutUrl":"https://payos.test/checkout","paymentLinkId":"postman_fixture"}}
                """)));
        wireMockServer.stubFor(get(urlPathMatching("/v2/payment-requests/[0-9]+"))
                .willReturn(okJson("{\"code\":\"00\",\"data\":{\"status\":\"PENDING\"}}")));
        wireMockServer.stubFor(post(urlPathMatching("/v2/payment-requests/[0-9]+/cancel"))
                .willReturn(okJson("{\"code\":\"00\"}")));
    }

    private static String batchResponse(String... predictions) {
        return "{\"total\":" + predictions.length + ",\"predictions\":[" + String.join(",", predictions) + "]}";
    }

    private void aiBatch(String id1, String text1, String id2, String text2, boolean negativeSecond) {
        String response = "{\"total\":2,\"predictions\":["
                + prediction(id1, text1, false) + "," + prediction(id2, text2, negativeSecond) + "]}";
        wireMockServer.stubFor(post(urlEqualTo("/predict/batch"))
                .withRequestBody(matchingJsonPath("$.comments[0].id", equalTo(id1)))
                .withRequestBody(matchingJsonPath("$.comments[1].id", equalTo(id2)))
                .willReturn(okJson(response)));
    }

    private String prediction(String id, String text, boolean negative) {
        return prediction(id, text, text, negative);
    }

    private String prediction(String id, String text, String processedText, boolean negative) {
        Map<String, Object> payload = new LinkedHashMap<>();
        if (id != null) {
            payload.put("id", id);
        }
        payload.put("text", text);
        payload.put("processed_text", processedText);
        payload.put("toxicity", task(negative ? "TOXIC" : "NON-TOXIC", negative ? 1 : 0));
        payload.put("hate_speech", task(negative ? "OFFENSIVE" : "CLEAN", negative ? 1 : 0));
        payload.put("sentiment", task(negative ? "NEGATIVE" : "POSITIVE", negative ? 0 : 2));
        return json(payload);
    }

    private static Map<String, Object> task(String label, int labelId) {
        return Map.of("label", label, "label_id", labelId, "confidence", 1.0, "probabilities", Map.of(label, 1.0));
    }

    private void oauth(String code, String id, String username) {
        wireMockServer.stubFor(post(urlEqualTo("/oauth/access_token")).withRequestBody(containing("code=" + code))
                .willReturn(okJson(json(Map.of("access_token", "token_" + id, "user_id", id)))));
        wireMockServer.stubFor(get(urlPathEqualTo("/me")).withQueryParam("access_token", equalTo("token_" + id))
                .willReturn(okJson(json(Map.of("id", id, "username", username, "name", username)))));
    }

    private void conversation(String id, ResponseDefinitionBuilder response) {
        wireMockServer.stubFor(get(urlPathEqualTo("/v1.0/" + id + "/conversation")).willReturn(response));
    }

    private void commentWithPrediction(String postId, String commentId, String parentId) {
        commentRepository.save(Comment.builder().threadsPostId(postId).threadsCommentId(commentId)
                .text("Bình luận mẫu").username("fixture").threadsTimestamp(STAMP)
                .isReply(parentId != null).parentId(parentId).build());
        predictionRepository.save(Prediction.builder().threadsPostId(postId).threadsCommentId(commentId)
                .toxicityLabel("NON-TOXIC").toxicityConfidence(0.98)
                .hateSpeechLabel("CLEAN").hateSpeechConfidence(0.98)
                .sentimentLabel("POSITIVE").sentimentConfidence(0.98).build());
    }

    private void postFixture(String id, String owner) {
        postRepository.save(Post.builder().threadsPostId(id).threadsUserId(owner)
                .text("Bài viết fixture").threadsTimestamp(STAMP).analyzed(false).totalReplies(0).build());
    }

    private User user(String id, User.Role role) {
        return userRepository.save(User.builder().threadsUserId(id).username(id)
                .role(role).status(User.UserStatus.ACTIVE).build());
    }

    private void setBlocked(User user) {
        user.setStatus(User.UserStatus.BLOCKED);
        user.setBlockedUntil(LocalDateTime.now().plusDays(1));
        user.setBlockReason("Tài khoản fixture bị khóa");
        userRepository.save(user);
    }

    private String loginFixture(String code) throws Exception {
        return fixtureSession("GET", "/auth/threads/callback?code=" + code, 302);
    }

    private String fixtureSession(String method, String path, int status) throws Exception {
        return fixtureSession(method, path, status, null);
    }

    private String fixtureSession(String method, String path, int status, String body) throws Exception {
        try (HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()) {
            var request = HttpRequest.newBuilder(URI.create(baseUrl() + path)).timeout(Duration.ofSeconds(15));
            if (body == null) {
                request.method(method, HttpRequest.BodyPublishers.noBody());
            } else {
                request.header("Content-Type", "application/json").method(method, HttpRequest.BodyPublishers.ofString(body));
            }
            HttpResponse<Void> response = http.send(request.build(), HttpResponse.BodyHandlers.discarding());
            assertEquals(status, response.statusCode());
            return response.headers().firstValue("Set-Cookie").orElseThrow().split(";", 2)[0];
        }
    }

    private String baseUrl() {
        return "http://127.0.0.1:" + port;
    }

    private Map<String, String> prepareFixtureVariables(boolean fullCollection) throws Exception {
        Map<String, String> variables = new LinkedHashMap<>(Map.ofEntries(
                Map.entry("baseUrl", baseUrl()),
                Map.entry("postId", "excel_saved"),
                Map.entry("fixtureFrontendUrl", FRONTEND),
                Map.entry("fixtureNewUserCode", "new_user"),
                Map.entry("fixtureExistingUserCode", "existing_user"),
                Map.entry("fixtureBlockedUserCode", "blocked_user"),
                Map.entry("adminUser", ADMIN),
                Map.entry("adminPass", PASSWORD),
                Map.entry("fixtureAdminHeaderKey", ADMIN_HEADER_KEY)
        ));
        variables.put("offlineUserCookie", loginFixture("offline_user"));
        variables.put("blockedUserCookie", loginFixture("live_block_user"));
        User blocked = userRepository.findByThreadsUserId(LOCKED_DURING_SESSION).orElseThrow();
        setBlocked(blocked);
        User adminTarget = fullCollection ? user("postman_admin_target", User.Role.USER) : blocked;
        variables.put("userId", adminTarget.getId().toString());
        variables.put("noTokenCookie", fixtureSession("POST", "/__postman/session-without-token", 204));
        return variables;
    }

    private void writeEnvironment(Path environment, String name, Map<String, String> variables) throws Exception {
        var values = variables.entrySet().stream().map(entry -> Map.of(
                "key", entry.getKey(), "value", entry.getValue(), "enabled", true)).toList();
        jackson2Mapper.writeValue(environment.toFile(), Map.of(
                "name", name, "_postman_variable_scope", "environment", "values", values));
    }

    private void runNewman(Map<String, String> variables, boolean fullCollection, List<String> caseIds) throws Exception {
        Path collection = Path.of("..", "testing", "integration", "SocialCommentAnalyzer.postman_collection.json")
                .toAbsolutePath().normalize();
        Path environment = Files.createTempFile("sca-postman-excel-", ".json");
        Path runCollection = collection;
        try {
            writeEnvironment(environment, "Excel fixtures", variables);

            var collectionJson = jackson2Mapper.readTree(collection.toFile());
            if (fullCollection) {
                for (var group : collectionJson.path("item")) {
                    ((ArrayNode) group.path("item")).removeIf(item ->
                            EXCLUDED_CASES.contains(item.path("name").asText().split(" ", 2)[0]));
                }
                runCollection = Files.createTempFile("sca-postman-full-", ".json");
                jackson2Mapper.writeValue(runCollection.toFile(), collectionJson);
            }

            var args = new ArrayList<>(List.of("newman", "run",
                    runCollection.toString(), "-e", environment.toString(),
                    "--timeout-request", "30000", "--color", "off"));
            if (!fullCollection) {
                var originalNames = new LinkedHashMap<String, String>();
                for (var group : collectionJson.path("item")) {
                    for (var item : group.path("item")) {
                        if (item.has("request")) {
                            String name = item.path("name").asText();
                            originalNames.put(name.split(" ", 2)[0], name);
                        }
                    }
                }
                for (String caseId : caseIds) {
                    String name = originalNames.get(caseId);
                    assertNotNull(name, "Thiếu ca Postman gốc: " + caseId);
                    args.addAll(List.of("--folder", name));
                }
                if (!Boolean.getBoolean("postman.ci")) {
                    args.addAll(List.of("--folder", "Excel API - Dữ liệu fixture"));
                }
            }
            if (System.getProperty("os.name").startsWith("Windows")) {
                args.addAll(0, List.of("cmd.exe", "/d", "/c"));
            }
            Path report = Files.createTempFile(Path.of("target"), "postman-excel-", ".log");
            Process process = new ProcessBuilder(args).redirectErrorStream(true).redirectOutput(report.toFile()).start();
            if (!process.waitFor(4, TimeUnit.MINUTES)) {
                process.destroyForcibly();
                fail("Newman không hoàn tất trong 4 phút. Log: " + report);
            }
            System.out.print(Files.readString(report));
            assertEquals(0, process.exitValue(), "Có assertion Postman chưa đạt. Log: " + report);
        } finally {
            Files.deleteIfExists(environment);
            if (fullCollection && !runCollection.equals(collection)) {
                Files.deleteIfExists(runCollection);
            }
        }
    }

    private String json(Object value) {
        try {
            return jackson2Mapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Không thể tạo JSON fixture", e);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class SessionFixtureConfig {
        @Bean
        RouterFunction<ServerResponse> postmanSessionFixture() {
            return RouterFunctions.route().POST("/__postman/session-without-token", request -> {
                HttpSession session = request.servletRequest().getSession();
                session.setAttribute("threads_user_id", EXISTING);
                return ServerResponse.noContent().build();
            }).build();
        }
    }
}
