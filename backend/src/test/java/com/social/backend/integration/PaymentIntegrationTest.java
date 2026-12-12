package com.social.backend.integration;

import com.github.tomakehurst.wiremock.client.WireMock;
import com.social.backend.entity.PaymentTransaction;
import com.social.backend.entity.User;
import com.social.backend.entity.UserSubscription;
import com.social.backend.entity.VipPlan;
import com.social.backend.service.PayOSService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;

import java.math.BigDecimal;
import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Integration Test Luồng E: Thanh toán gói VIP qua PayOS, xác thực Webhook HMAC-SHA256 và kích hoạt Subscription.
 */
@DisplayName("Integration Test - PayOS Payment & Webhook (Luồng E)")
class PaymentIntegrationTest extends BaseIntegrationTest {

    private VipPlan ensureVipPlan() {
        return vipPlanRepository.findByPlanCode("VIP_30_DAYS")
                .orElseGet(() -> vipPlanRepository.save(VipPlan.builder()
                        .planCode("VIP_30_DAYS")
                        .planName("VIP 30 ngày")
                        .price(new BigDecimal("99000"))
                        .durationDays(30)
                        .isActive(true)
                        .build()));
    }

    private PaymentTransaction seedPendingOrder(User user, VipPlan plan, long orderCode) {
        UserSubscription sub = userSubscriptionRepository.save(UserSubscription.builder()
                .userId(user.getId())
                .vipPlanId(plan.getId())
                .status("PENDING")
                .build());

        return paymentTransactionRepository.save(PaymentTransaction.builder()
                .userId(user.getId())
                .subscriptionId(sub.getId())
                .orderCode(String.valueOf(orderCode))
                .paymentProvider("PAYOS")
                .amount(plan.getPrice())
                .currency("VND")
                .status("PENDING")
                .paymentMethod("VIETQR")
                .build());
    }

    @Test
    @DisplayName("IT-PAY-001: POST /api/payments/payos/create gọi PayOS qua WireMock và lưu giao dịch PENDING vào DB")
    void shouldCreatePaymentLinkAndPersistPendingTransaction() throws Exception {
        User user = userRepository.save(User.builder()
                .threadsUserId("u_pay_1")
                .username("payer_1")
                .role(User.Role.USER)
                .status(User.UserStatus.ACTIVE)
                .build());
        VipPlan plan = ensureVipPlan();

        wireMockServer.stubFor(WireMock.post(urlEqualTo("/v2/payment-requests"))
                .withHeader("x-client-id", equalTo("test_payos_client_id"))
                .withHeader("x-api-key", equalTo("test_payos_api_key"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                        .withBody("""
                                {
                                    "code": "00",
                                    "desc": "success",
                                    "data": {
                                        "checkoutUrl": "https://pay.payos.vn/web/mock-checkout",
                                        "qrCode": "000201010212...",
                                        "accountNumber": "123456789",
                                        "accountName": "SOCIAL ANALYZER",
                                        "bin": "970415",
                                        "paymentLinkId": "plink_001"
                                    }
                                }
                                """)));

        MockHttpSession session = createUserSession(user.getThreadsUserId(), "tok_pay");

        mockMvc.perform(post("/api/payments/payos/create")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vipPlanId\": " + plan.getId() + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checkoutUrl").value("https://pay.payos.vn/web/mock-checkout"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.orderCode").isNumber());

        List<PaymentTransaction> txs = paymentTransactionRepository.findAll();
        assertEquals(1, txs.size());
        assertEquals("PENDING", txs.get(0).getStatus());
        assertEquals(user.getId(), txs.get(0).getUserId());
    }

    @Test
    @DisplayName("IT-PAY-002: Webhook PayOS chữ ký HMAC-SHA256 hợp lệ cập nhật SUCCESS và kích hoạt gói VIP")
    void shouldActivateVipSubscriptionOnValidWebhook() throws Exception {
        User user = userRepository.save(User.builder()
                .threadsUserId("u_pay_2")
                .username("payer_2")
                .role(User.Role.USER)
                .status(User.UserStatus.ACTIVE)
                .build());
        VipPlan plan = ensureVipPlan();

        long orderCode = 20261211001L;
        seedPendingOrder(user, plan, orderCode);

        // Sắp xếp alphabet các trường trong "data": amount, description, orderCode, reference
        String dataToSign = "amount=99000&description=Thanh toan VIP&orderCode=" + orderCode + "&reference=REF999";
        String validSignature = PayOSService.hmacSha256(dataToSign, "test_payos_checksum_key_32_bytes_min");

        String webhookPayload = """
                {
                    "code": "00",
                    "desc": "success",
                    "success": true,
                    "data": {
                        "orderCode": %d,
                        "amount": 99000,
                        "description": "Thanh toan VIP",
                        "reference": "REF999"
                    },
                    "signature": "%s"
                }
                """.formatted(orderCode, validSignature);

        mockMvc.perform(post("/api/payments/payos/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(webhookPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        PaymentTransaction updatedTx = paymentTransactionRepository.findByOrderCode(String.valueOf(orderCode)).orElseThrow();
        assertEquals("SUCCESS", updatedTx.getStatus());

        List<UserSubscription> subs = userSubscriptionRepository.findByUserIdOrderByCreatedAtDesc(user.getId());
        assertEquals(1, subs.size());
        assertEquals("ACTIVE", subs.get(0).getStatus());
        assertNotNull(subs.get(0).getEndAt());
    }

    @Test
    @DisplayName("IT-PAY-003: Từ chối kích hoạt VIP khi Webhook PayOS có chữ ký giả mạo")
    void shouldIgnoreWebhookWithInvalidSignature() throws Exception {
        User user = userRepository.save(User.builder()
                .threadsUserId("u_pay_3")
                .username("payer_3")
                .role(User.Role.USER)
                .status(User.UserStatus.ACTIVE)
                .build());
        VipPlan plan = ensureVipPlan();

        long orderCode = 20261211002L;
        seedPendingOrder(user, plan, orderCode);

        String forgedPayload = """
                {
                    "code": "00",
                    "desc": "success",
                    "success": true,
                    "data": {
                        "orderCode": %d,
                        "amount": 99000,
                        "description": "Thanh toan VIP"
                    },
                    "signature": "forged_invalid_signature_000000"
                }
                """.formatted(orderCode);

        mockMvc.perform(post("/api/payments/payos/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(forgedPayload))
                .andExpect(status().isOk());

        PaymentTransaction txAfter = paymentTransactionRepository.findByOrderCode(String.valueOf(orderCode)).orElseThrow();
        assertEquals("PENDING", txAfter.getStatus(), "Không được đổi sang SUCCESS nếu chữ ký sai");
        UserSubscription subAfter = userSubscriptionRepository.findByUserIdOrderByCreatedAtDesc(user.getId()).get(0);
        assertEquals("PENDING", subAfter.getStatus());
    }

    @Test
    @DisplayName("IT-PAY-004: POST /api/payments/payos/cancel/{orderCode} cập nhật trạng thái CANCELLED")
    void shouldCancelPendingPaymentTransaction() throws Exception {
        User user = userRepository.save(User.builder()
                .threadsUserId("u_pay_4")
                .username("payer_4")
                .role(User.Role.USER)
                .status(User.UserStatus.ACTIVE)
                .build());
        VipPlan plan = ensureVipPlan();

        long orderCode = 20261211003L;
        seedPendingOrder(user, plan, orderCode);

        wireMockServer.stubFor(WireMock.post(urlEqualTo("/v2/payment-requests/" + orderCode + "/cancel"))
                .willReturn(aResponse().withStatus(200).withBody("{\"code\":\"00\"}")));

        mockMvc.perform(post("/api/payments/payos/cancel/" + orderCode)
                        .param("reason", "Người dùng đổi ý"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        PaymentTransaction txAfter = paymentTransactionRepository.findByOrderCode(String.valueOf(orderCode)).orElseThrow();
        assertEquals("CANCELLED", txAfter.getStatus());
    }
}
