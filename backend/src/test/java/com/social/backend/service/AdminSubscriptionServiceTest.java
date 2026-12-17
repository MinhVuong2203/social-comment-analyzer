package com.social.backend.service;

import com.social.backend.entity.UserSubscription;
import com.social.backend.entity.VipPlan;
import com.social.backend.repository.PaymentTransactionRepository;
import com.social.backend.repository.UserRepository;
import com.social.backend.repository.UserSubscriptionRepository;
import com.social.backend.repository.VipPlanRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminSubscriptionServiceTest {

    @Mock
    private VipPlanRepository vipPlanRepository;

    @Mock
    private UserSubscriptionRepository userSubscriptionRepository;

    @Mock
    private PaymentTransactionRepository paymentTransactionRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private AdminAuditLogService auditLogService;

    @InjectMocks
    private AdminSubscriptionService subscriptionService;

    @Test
    @DisplayName("BUG-005: Trạng thái subscription không hợp lệ -> ném IllegalArgumentException thay vì lỗi DB 500")
    void updateSubscriptionStatusRejectsInvalidStatus() {
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> subscriptionService.updateSubscriptionStatus(56L, "ABC")
        );
        assertTrue(ex.getMessage().contains("không hợp lệ"));
        verify(userSubscriptionRepository, never()).save(any());
    }

    @Test
    @DisplayName("BUG-005: Trạng thái null hoặc rỗng -> ném IllegalArgumentException")
    void updateSubscriptionStatusRejectsBlankOrNullStatus() {
        assertThrows(IllegalArgumentException.class, () -> subscriptionService.updateSubscriptionStatus(56L, null));
        assertThrows(IllegalArgumentException.class, () -> subscriptionService.updateSubscriptionStatus(56L, "   "));
        verify(userSubscriptionRepository, never()).save(any());
    }

    @Test
    @DisplayName("Cập nhật trạng thái hợp lệ (active chữ thường) -> chuẩn hóa ACTIVE và lưu thành công")
    void updateSubscriptionStatusAcceptsValidStatusCaseInsensitive() {
        UserSubscription sub = UserSubscription.builder()
                .id(56L)
                .userId(1L)
                .vipPlanId(1L)
                .vipPlan(VipPlan.builder().id(1L).durationDays(30).build())
                .status("PENDING")
                .build();

        when(userSubscriptionRepository.findById(56L)).thenReturn(Optional.of(sub));
        when(userSubscriptionRepository.save(any(UserSubscription.class))).thenAnswer(inv -> inv.getArgument(0));

        UserSubscription saved = subscriptionService.updateSubscriptionStatus(56L, " active ");
        assertEquals("ACTIVE", saved.getStatus());
        assertNotNull(saved.getStartAt());
        assertNotNull(saved.getEndAt());
        verify(auditLogService).log(eq("admin"), eq("UPDATE_SUB_STATUS"), eq("SUBSCRIPTION"), eq("56"), anyString());
    }
}
