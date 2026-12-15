package com.social.backend.service;

import com.social.backend.dto.VipPlanDto;
import com.social.backend.entity.PaymentTransaction;
import com.social.backend.entity.User;
import com.social.backend.entity.UserSubscription;
import com.social.backend.entity.VipPlan;
import com.social.backend.repository.PaymentTransactionRepository;
import com.social.backend.repository.UserRepository;
import com.social.backend.repository.UserSubscriptionRepository;
import com.social.backend.repository.VipPlanRepository;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class AdminSubscriptionService {

    private static final Set<String> VALID_SUBSCRIPTION_STATUSES = Set.of(
            "PENDING", "ACTIVE", "EXPIRED", "CANCELLED", "FAILED"
    );

    private final VipPlanRepository vipPlanRepository;
    private final UserSubscriptionRepository userSubscriptionRepository;
    private final PaymentTransactionRepository paymentTransactionRepository;
    private final UserRepository userRepository;
    private final AdminAuditLogService auditLogService;

    /**
     * Khởi tạo các gói VIP mặc định từ Database Schema nếu bảng còn trống
     */
    @PostConstruct
    public void initDefaultPlans() {
        try {
            if (vipPlanRepository.count() == 0) {
                log.info("Bảng vip_plans chưa có dữ liệu, đang khởi tạo 3 gói VIP mẫu...");
                List<VipPlan> defaults = List.of(
                        VipPlan.builder()
                                .planCode("VIP_30_DAYS")
                                .planName("VIP 30 ngày")
                                .description("Quyền sử dụng VIP trong 30 ngày")
                                .price(new BigDecimal("99000"))
                                .durationDays(30)
                                .isActive(true)
                                .build(),
                        VipPlan.builder()
                                .planCode("VIP_90_DAYS")
                                .planName("VIP 90 ngày")
                                .description("Quyền sử dụng VIP trong 90 ngày")
                                .price(new BigDecimal("249000"))
                                .durationDays(90)
                                .isActive(true)
                                .build(),
                        VipPlan.builder()
                                .planCode("VIP_365_DAYS")
                                .planName("VIP 365 ngày")
                                .description("Quyền sử dụng VIP trong 365 ngày")
                                .price(new BigDecimal("799000"))
                                .durationDays(365)
                                .isActive(true)
                                .build()
                );
                vipPlanRepository.saveAll(defaults);
                log.info("Đã khởi tạo thành công 3 gói VIP.");
            }
        } catch (Exception e) {
            log.warn("Không thể nạp dữ liệu gói VIP mặc định (có thể bảng chưa được sinh): {}", e.getMessage());
        }
    }

    /**
     * Lấy toàn bộ danh sách gói VIP kèm số lượng hội viên đang hoạt động
     */
    @Transactional(readOnly = true)
    public List<VipPlanDto.PlanResponse> getAllPlans() {
        List<VipPlan> plans = vipPlanRepository.findAllByOrderByPriceAsc();
        List<VipPlanDto.PlanResponse> results = new ArrayList<>();

        for (VipPlan p : plans) {
            long activeSubs = userSubscriptionRepository.countByVipPlanIdAndStatus(p.getId(), "ACTIVE");
            results.add(VipPlanDto.PlanResponse.builder()
                    .id(p.getId())
                    .planCode(p.getPlanCode())
                    .planName(p.getPlanName())
                    .description(p.getDescription())
                    .price(p.getPrice())
                    .durationDays(p.getDurationDays())
                    .isActive(p.getIsActive())
                    .activeSubscribers(activeSubs)
                    .createdAt(p.getCreatedAt())
                    .updatedAt(p.getUpdatedAt())
                    .build());
        }
        return results;
    }

    /**
     * Thêm gói VIP mới
     */
    @Transactional
    public VipPlan createPlan(VipPlanDto.PlanRequest request) {
        String cleanCode = request.planCode().trim().toUpperCase();
        if (vipPlanRepository.existsByPlanCode(cleanCode)) {
            throw new IllegalArgumentException("Mã gói VIP '" + cleanCode + "' đã tồn tại!");
        }

        VipPlan plan = VipPlan.builder()
                .planCode(cleanCode)
                .planName(request.planName().trim())
                .description(request.description())
                .price(request.price())
                .durationDays(request.durationDays())
                .isActive(request.isActive() != null ? request.isActive() : true)
                .build();

        VipPlan saved = vipPlanRepository.save(plan);
        auditLogService.log("admin", "CREATE_VIP_PLAN", "VIP_PLAN", saved.getPlanCode(),
                "Tạo mới gói VIP '" + saved.getPlanName() + "' (Giá: " + saved.getPrice() + " đ, Thời hạn: " + saved.getDurationDays() + " ngày)");
        return saved;
    }

    /**
     * Cập nhật thông tin gói VIP
     */
    @Transactional
    public VipPlan updatePlan(Long id, VipPlanDto.PlanRequest request) {
        VipPlan plan = vipPlanRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy gói VIP ID: " + id));

        String cleanCode = request.planCode().trim().toUpperCase();
        if (!plan.getPlanCode().equalsIgnoreCase(cleanCode) && vipPlanRepository.existsByPlanCode(cleanCode)) {
            throw new IllegalArgumentException("Mã gói VIP '" + cleanCode + "' đã được sử dụng bởi gói khác!");
        }

        plan.setPlanCode(cleanCode);
        plan.setPlanName(request.planName().trim());
        plan.setDescription(request.description());
        plan.setPrice(request.price());
        plan.setDurationDays(request.durationDays());
        if (request.isActive() != null) {
            plan.setIsActive(request.isActive());
        }

        VipPlan updated = vipPlanRepository.save(plan);
        auditLogService.log("admin", "UPDATE_VIP_PLAN", "VIP_PLAN", updated.getPlanCode(),
                "Cập nhật thông tin gói VIP '" + updated.getPlanName() + "'");
        return updated;
    }

    /**
     * Bật / Tắt trạng thái kích hoạt của gói VIP
     */
    @Transactional
    public VipPlan togglePlanActive(Long id) {
        VipPlan plan = vipPlanRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy gói VIP ID: " + id));

        plan.setIsActive(!Boolean.TRUE.equals(plan.getIsActive()));
        VipPlan saved = vipPlanRepository.save(plan);
        auditLogService.log("admin", "TOGGLE_VIP_PLAN", "VIP_PLAN", saved.getPlanCode(),
                (Boolean.TRUE.equals(saved.getIsActive()) ? "Kích hoạt" : "Vô hiệu hóa") + " gói VIP '" + saved.getPlanName() + "'");
        return saved;
    }

    /**
     * Xóa gói VIP
     */
    @Transactional
    public void deletePlan(Long id) {
        VipPlan plan = vipPlanRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy gói VIP ID: " + id));

        long count = userSubscriptionRepository.countByVipPlanIdAndStatus(id, "ACTIVE");
        if (count > 0) {
            throw new IllegalStateException("Không thể xóa gói VIP đang có " + count + " hội viên hoạt động. Bạn có thể vô hiệu hóa gói này thay vì xóa.");
        }

        String planName = plan.getPlanName();
        vipPlanRepository.delete(plan);
        auditLogService.log("admin", "DELETE_VIP_PLAN", "VIP_PLAN", String.valueOf(id),
                "Xóa gói VIP '" + planName + "' (ID: " + id + ")");
    }

    /**
     * Lấy danh sách đăng ký VIP người dùng
     */
    @Transactional(readOnly = true)
    public List<VipPlanDto.SubscriptionResponse> getAllSubscriptions(String statusFilter) {
        List<UserSubscription> list = (statusFilter != null && !statusFilter.isBlank())
                ? userSubscriptionRepository.findByStatusOrderByCreatedAtDesc(statusFilter.toUpperCase())
                : userSubscriptionRepository.findAllByOrderByCreatedAtDesc();

        Map<Long, User> userCache = new HashMap<>();
        OffsetDateTime now = OffsetDateTime.now();

        List<VipPlanDto.SubscriptionResponse> responseList = new ArrayList<>();
        for (UserSubscription s : list) {
            User user = userCache.computeIfAbsent(s.getUserId(), uId -> userRepository.findById(uId).orElse(null));

            Long daysLeft = null;
            if (s.getEndAt() != null) {
                long days = ChronoUnit.DAYS.between(now, s.getEndAt());
                daysLeft = Math.max(0, days);
            }

            VipPlan plan = s.getVipPlan();
            String planCode = plan != null ? plan.getPlanCode() : "N/A";
            String planName = plan != null ? plan.getPlanName() : ("Gói #" + s.getVipPlanId());

            responseList.add(VipPlanDto.SubscriptionResponse.builder()
                    .id(s.getId())
                    .userId(s.getUserId())
                    .threadsUserId(user != null ? user.getThreadsUserId() : null)
                    .username(user != null ? user.getUsername() : ("User #" + s.getUserId()))
                    .vipPlanId(s.getVipPlanId())
                    .planCode(planCode)
                    .planName(planName)
                    .status(s.getStatus())
                    .startAt(s.getStartAt())
                    .endAt(s.getEndAt())
                    .daysRemaining(daysLeft)
                    .createdAt(s.getCreatedAt())
                    .build());
        }

        return responseList;
    }

    /**
     * Cập nhật trạng thái đăng ký VIP (ACTIVE, CANCELLED, EXPIRED...)
     */
    @Transactional
    public UserSubscription updateSubscriptionStatus(Long id, String status) {
        if (status == null || status.isBlank()) {
            throw new IllegalArgumentException(
                    "Trạng thái không hợp lệ (chỉ nhận: PENDING, ACTIVE, EXPIRED, CANCELLED, FAILED)"
            );
        }

        String upper = status.trim().toUpperCase(Locale.ROOT);
        if (!VALID_SUBSCRIPTION_STATUSES.contains(upper)) {
            throw new IllegalArgumentException(
                    "Trạng thái không hợp lệ: '" + status + "' (chỉ nhận: PENDING, ACTIVE, EXPIRED, CANCELLED, FAILED)"
            );
        }

        UserSubscription sub = userSubscriptionRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy lượt đăng ký ID: " + id));

        sub.setStatus(upper);

        if ("ACTIVE".equals(upper)) {
            if (sub.getStartAt() == null) {
                sub.setStartAt(OffsetDateTime.now());
            }
            if (sub.getEndAt() == null || sub.getEndAt().isBefore(OffsetDateTime.now())) {
                VipPlan plan = sub.getVipPlan();
                int days = (plan != null && plan.getDurationDays() != null) ? plan.getDurationDays() : 30;
                sub.setEndAt(OffsetDateTime.now().plusDays(days));
            }
        }

        UserSubscription saved = userSubscriptionRepository.save(sub);
        auditLogService.log("admin", "UPDATE_SUB_STATUS", "SUBSCRIPTION", String.valueOf(id),
                "Cập nhật trạng thái đăng ký VIP #" + id + " sang '" + upper + "'");
        return saved;
    }

    /**
     * Cấp quyền VIP thủ công cho người dùng
     */
    @Transactional
    public UserSubscription manualGrantSubscription(VipPlanDto.ManualGrantRequest request) {
        VipPlan plan = vipPlanRepository.findById(request.vipPlanId())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy gói VIP ID: " + request.vipPlanId()));

        String userLabel = userRepository.findById(request.userId())
                .map(u -> "@" + u.getUsername())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy người dùng ID: " + request.userId()));

        int duration = (request.customDurationDays() != null && request.customDurationDays() > 0)
                ? request.customDurationDays()
                : plan.getDurationDays();

        OffsetDateTime start = OffsetDateTime.now();
        OffsetDateTime end = start.plusDays(duration);

        // Đóng các gói ACTIVE cũ của user để tránh trùng lặp trạng thái ACTIVE
        java.util.List<UserSubscription> existingSubs = userSubscriptionRepository.findByUserIdOrderByCreatedAtDesc(request.userId());
        for (UserSubscription existing : existingSubs) {
            if ("ACTIVE".equalsIgnoreCase(existing.getStatus())) {
                existing.setStatus("REPLACED");
                existing.setEndAt(start);
                userSubscriptionRepository.save(existing);
            }
        }

        UserSubscription sub = UserSubscription.builder()
                .userId(request.userId())
                .vipPlanId(plan.getId())
                .status("ACTIVE")
                .startAt(start)
                .endAt(end)
                .build();

        UserSubscription saved = userSubscriptionRepository.save(sub);
        auditLogService.log("admin", "GRANT_VIP", "SUBSCRIPTION", String.valueOf(request.userId()),
                "Cấp thủ công quyền VIP (" + plan.getPlanName() + ", " + duration + " ngày) cho " + userLabel);
        return saved;
    }

    /**
     * Thu hồi quyền VIP đang hoạt động của người dùng (đưa về gói Free)
     */
    @Transactional
    public java.util.Map<String, Object> revokeUserVip(Long userId) {
        String userLabel = userRepository.findById(userId)
                .map(u -> "@" + u.getUsername())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy người dùng ID: " + userId));

        OffsetDateTime now = OffsetDateTime.now();
        java.util.List<UserSubscription> existingSubs = userSubscriptionRepository.findByUserIdOrderByCreatedAtDesc(userId);
        int revokedCount = 0;

        for (UserSubscription existing : existingSubs) {
            if ("ACTIVE".equalsIgnoreCase(existing.getStatus())) {
                existing.setStatus("CANCELLED");
                existing.setEndAt(now);
                userSubscriptionRepository.save(existing);
                revokedCount++;
            }
        }

        if (revokedCount == 0) {
            throw new IllegalArgumentException("Người dùng " + userLabel + " hiện không có gói VIP nào đang hoạt động.");
        }

        auditLogService.log("admin", "REVOKE_VIP", "SUBSCRIPTION", String.valueOf(userId),
                "Thu hồi sớm quyền VIP của " + userLabel + " (" + revokedCount + " gói đang hoạt động)");

        return java.util.Map.of(
                "userId", userId,
                "revokedCount", revokedCount,
                "message", "Đã thu hồi quyền VIP của " + userLabel + "."
        );
    }

    /**
     * Lấy danh sách giao dịch thanh toán VIP
     */
    @Transactional(readOnly = true)
    public List<PaymentTransaction> getAllPaymentTransactions() {
        return paymentTransactionRepository.findAllByOrderByCreatedAtDesc();
    }

    /**
     * Thống kê tổng quan về VIP (hỗ trợ lọc thời gian theo số ngày)
     */
    @Transactional(readOnly = true)
    public VipPlanDto.OverviewStats getOverviewStats(Integer days) {
        long totalPlans = vipPlanRepository.count();
        long activePlans = vipPlanRepository.findAll().stream().filter(p -> Boolean.TRUE.equals(p.getIsActive())).count();

        long activeSubs;
        long pendingSubs;
        List<PaymentTransaction> payments;

        if (days != null && days > 0) {
            OffsetDateTime since = OffsetDateTime.now().minusDays(days);
            payments = paymentTransactionRepository.findByCreatedAtGreaterThanEqual(since);
            activeSubs = userSubscriptionRepository.countByStatusAndCreatedAtGreaterThanEqual("ACTIVE", since);
            pendingSubs = userSubscriptionRepository.countByStatusAndCreatedAtGreaterThanEqual("PENDING", since);
        } else {
            payments = paymentTransactionRepository.findAll();
            activeSubs = userSubscriptionRepository.countByStatus("ACTIVE");
            pendingSubs = userSubscriptionRepository.countByStatus("PENDING");
        }

        BigDecimal totalRevenue = payments.stream()
                .filter(p -> "SUCCESS".equalsIgnoreCase(p.getStatus()) && p.getAmount() != null)
                .map(PaymentTransaction::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Double revenueGrowthRate = null;
        Double subscriptionsGrowthRate = null;

        if (days != null && days > 0) {
            OffsetDateTime now = OffsetDateTime.now();
            OffsetDateTime currentStart = now.minusDays(days);
            OffsetDateTime prevStart = now.minusDays(days * 2L);

            // Tính tăng trưởng doanh thu so với kỳ trước
            List<PaymentTransaction> prevPayments = paymentTransactionRepository.findByCreatedAtBetween(prevStart, currentStart);
            BigDecimal prevRevenue = prevPayments.stream()
                    .filter(p -> "SUCCESS".equalsIgnoreCase(p.getStatus()) && p.getAmount() != null)
                    .map(PaymentTransaction::getAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            if (prevRevenue.compareTo(BigDecimal.ZERO) > 0) {
                revenueGrowthRate = totalRevenue.subtract(prevRevenue)
                        .divide(prevRevenue, 4, java.math.RoundingMode.HALF_UP)
                        .multiply(BigDecimal.valueOf(100))
                        .doubleValue();
            } else {
                revenueGrowthRate = totalRevenue.compareTo(BigDecimal.ZERO) > 0 ? 100.0 : 0.0;
            }

            // Tính tăng trưởng đăng ký VIP so với kỳ trước
            long prevSubs = userSubscriptionRepository.countByStatusAndCreatedAtBetween("ACTIVE", prevStart, currentStart);
            if (prevSubs > 0) {
                subscriptionsGrowthRate = ((double) (activeSubs - prevSubs) / prevSubs) * 100.0;
            } else {
                subscriptionsGrowthRate = activeSubs > 0 ? 100.0 : 0.0;
            }
        }

        return VipPlanDto.OverviewStats.builder()
                .totalPlans(totalPlans)
                .activePlans(activePlans)
                .activeSubscriptions(activeSubs)
                .pendingSubscriptions(pendingSubs)
                .totalRevenue(totalRevenue)
                .totalTransactions(payments.size())
                .revenueGrowthRate(revenueGrowthRate)
                .subscriptionsGrowthRate(subscriptionsGrowthRate)
                .build();
    }

    @Transactional(readOnly = true)
    public VipPlanDto.OverviewStats getOverviewStats() {
        return getOverviewStats(null);
    }
}

