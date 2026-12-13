package com.social.backend.service;

import com.social.backend.dto.AiDto;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class PreCheckService {

    // --- Soft Rewrite Lexicon ---
    private static final Map<String, String[]> SOFT_REWRITE_RULES = Map.ofEntries(
            Map.entry("ngu", new String[]{"chưa hợp lý", "Thay từ công kích trí tuệ bằng nhận xét khách quan"}),
            Map.entry("óc chó", new String[]{"chưa thuyết phục", "Tránh dùng từ ngữ xúc phạm nặng nề"}),
            Map.entry("đần", new String[]{"chưa rõ ràng", "Diễn đạt lại nhẹ nhàng hơn"}),
            Map.entry("rác", new String[]{"chưa đạt kỳ vọng", "Nên góp ý cụ thể điểm chưa tốt thay vì chê chung"}),
            Map.entry("vô dụng", new String[]{"chưa hiệu quả", "Tập trung vào giải pháp cải thiện"}),
            Map.entry("lừa đảo", new String[]{"thiếu minh bạch / không đúng như mô tả", "Nêu sự việc cụ thể tránh quy kết nặng dễ vi phạm"}),
            Map.entry("cút", new String[]{"xin dừng trao đổi tại đây", "Giữ thái độ lịch sự khi kết thúc tranh luận"}),
            Map.entry("biến", new String[]{"vui lòng rời khỏi cuộc trò chuyện", "Tránh ngôn từ xua đuổi gay gắt"}),
            Map.entry("khốn nạn", new String[]{"cách xử lý rất thiếu tôn trọng", "Mô tả hành vi thay vì công kích cá nhân"}),
            Map.entry("tệ hại", new String[]{"cần cải thiện nhiều", "Giảm mức độ gay gắt của nhận xét"}),
            Map.entry("phế", new String[]{"chưa phát huy tác dụng", "Góp ý mang tính xây dựng hơn"}),
            Map.entry("điên", new String[]{"hơi khó hiểu", "Tránh từ ngữ mang tính công kích"})
    );

    private final AiServiceClient aiServiceClient;
    private final JdbcTemplate jdbcTemplate;

    public PreCheckService(AiServiceClient aiServiceClient, JdbcTemplate jdbcTemplate) {
        this.aiServiceClient = aiServiceClient;
        this.jdbcTemplate = jdbcTemplate;
    }

    // --- Core Draft Check ---
    public AiDto.PreCheckResponse checkDraft(String text, String targetType, String threadsUserId) {
        AiDto.ExplainResponse explain = aiServiceClient.explain(text);

        double toxicProb = extractProb(explain.toxicity(), "TOXIC");
        double hateProb = extractProb(explain.hate_speech(), "HATE");
        double offensiveProb = extractProb(explain.hate_speech(), "OFFENSIVE");
        double negativeProb = extractProb(explain.sentiment(), "NEGATIVE");

        int safetyScore = computeSafetyScore(toxicProb, hateProb, offensiveProb, negativeProb);
        String riskLevel = determineRiskLevel(explain, safetyScore);

        int[] thresholds = loadUserThresholds(threadsUserId);
        List<String> thresholdWarnings = evaluateThresholdWarnings(
                toxicProb, hateProb, offensiveProb, negativeProb,
                explain, thresholds[0], thresholds[1], thresholds[2]
        );

        List<AiDto.TokenHighlightDto> riskyTokens = collectRiskyTokens(explain);
        List<AiDto.RewriteSuggestionDto> suggestions = buildSuggestions(text, riskyTokens, riskLevel);
        String verdict = buildVerdict(riskLevel, targetType, safetyScore);

        return new AiDto.PreCheckResponse(
                explain.text(),
                explain.processed_text(),
                safetyScore,
                riskLevel,
                verdict,
                !thresholdWarnings.isEmpty(),
                thresholdWarnings,
                riskyTokens,
                suggestions,
                explain
        );
    }

    // --- Scoring & Thresholds ---
    private double extractProb(AiDto.TaskExplanationDto task, String label) {
        if (task == null || task.probabilities() == null) return 0.0;
        Double val = task.probabilities().get(label);
        return val != null ? val : 0.0;
    }

    private int computeSafetyScore(double toxicProb, double hateProb, double offensiveProb, double negativeProb) {
        double penalty = toxicProb * 50.0 + hateProb * 35.0 + offensiveProb * 20.0 + negativeProb * 15.0;
        return (int) Math.max(0, Math.min(100, Math.round(100.0 - penalty)));
    }

    private String determineRiskLevel(AiDto.ExplainResponse explain, int safetyScore) {
        String toxLabel = explain.toxicity() != null ? explain.toxicity().label() : "NON-TOXIC";
        String hateLabel = explain.hate_speech() != null ? explain.hate_speech().label() : "CLEAN";
        if ("TOXIC".equalsIgnoreCase(toxLabel) || "HATE".equalsIgnoreCase(hateLabel) || safetyScore < 55) {
            return "HIGH_RISK";
        }
        String sentLabel = explain.sentiment() != null ? explain.sentiment().label() : "NEUTRAL";
        if ("OFFENSIVE".equalsIgnoreCase(hateLabel) || ("NEGATIVE".equalsIgnoreCase(sentLabel) && safetyScore < 80) || safetyScore < 75) {
            return "CAUTION";
        }
        return "SAFE";
    }

    private int[] loadUserThresholds(String threadsUserId) {
        int[] defaults = new int[]{50, 50, 50};
        if (threadsUserId == null || threadsUserId.isBlank()) {
            return defaults;
        }
        try {
            var rows = jdbcTemplate.queryForList(
                    "SELECT toxic_threshold, hate_threshold, sentiment_threshold FROM user_settings WHERE threads_user_id = ?",
                    threadsUserId
            );
            if (!rows.isEmpty()) {
                Map<String, Object> row = rows.get(0);
                defaults[0] = toInt(row.get("toxic_threshold"), 50);
                defaults[1] = toInt(row.get("hate_threshold"), 50);
                defaults[2] = toInt(row.get("sentiment_threshold"), 50);
            }
        } catch (Exception ignored) {
        }
        return defaults;
    }

    private int toInt(Object val, int fallback) {
        if (val instanceof Number n) return n.intValue();
        try {
            return val != null ? Integer.parseInt(val.toString()) : fallback;
        } catch (Exception e) {
            return fallback;
        }
    }

    private List<String> evaluateThresholdWarnings(
            double toxicProb,
            double hateProb,
            double offensiveProb,
            double negativeProb,
            AiDto.ExplainResponse explain,
            int toxicThresh,
            int hateThresh,
            int sentThresh
    ) {
        List<String> warnings = new ArrayList<>();
        int toxPct = (int) Math.round(toxicProb * 100);
        if (toxPct >= toxicThresh) {
            warnings.add("Độ độc hại " + toxPct + "% vượt ngưỡng cá nhân (≥" + toxicThresh + "%)");
        }
        int hateOrOffPct = (int) Math.round(Math.max(hateProb, offensiveProb) * 100);
        String hateLbl = explain.hate_speech() != null ? explain.hate_speech().label() : "CLEAN";
        if (hateOrOffPct >= hateThresh && !"CLEAN".equalsIgnoreCase(hateLbl)) {
            warnings.add("Ngôn từ công kích/thù ghét " + hateOrOffPct + "% vượt ngưỡng (≥" + hateThresh + "%)");
        }
        int negPct = (int) Math.round(negativeProb * 100);
        String sentLbl = explain.sentiment() != null ? explain.sentiment().label() : "NEUTRAL";
        if ("NEGATIVE".equalsIgnoreCase(sentLbl) && negPct >= sentThresh) {
            warnings.add("Cảm xúc tiêu cực " + negPct + "% vượt ngưỡng (≥" + sentThresh + "%)");
        }
        return warnings;
    }

    // --- Risk Tokens & Rewrite Suggestions ---
    private List<AiDto.TokenHighlightDto> collectRiskyTokens(AiDto.ExplainResponse explain) {
        Map<String, AiDto.TokenHighlightDto> merged = new LinkedHashMap<>();
        addTaskRisks(merged, explain.toxicity(), Set.of("TOXIC"));
        addTaskRisks(merged, explain.hate_speech(), Set.of("HATE", "OFFENSIVE"));
        addTaskRisks(merged, explain.sentiment(), Set.of("NEGATIVE"));
        return merged.values().stream()
                .sorted(Comparator.comparingDouble(AiDto.TokenHighlightDto::score).reversed())
                .limit(6)
                .toList();
    }

    private void addTaskRisks(
            Map<String, AiDto.TokenHighlightDto> merged,
            AiDto.TaskExplanationDto task,
            Set<String> riskyLabels
    ) {
        if (task == null || task.label() == null || !riskyLabels.contains(task.label().toUpperCase(Locale.ROOT))) {
            return;
        }
        if (task.top_tokens() == null) return;
        for (AiDto.TokenHighlightDto tok : task.top_tokens()) {
            if (tok.score() <= 0.01) continue;
            merged.merge(tok.token().toLowerCase(Locale.ROOT), tok, (a, b) -> a.score() >= b.score() ? a : b);
        }
    }

    private List<AiDto.RewriteSuggestionDto> buildSuggestions(
            String text,
            List<AiDto.TokenHighlightDto> riskyTokens,
            String riskLevel
    ) {
        List<AiDto.RewriteSuggestionDto> list = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String lowerText = text == null ? "" : text.toLowerCase(Locale.ROOT);

        for (Map.Entry<String, String[]> rule : SOFT_REWRITE_RULES.entrySet()) {
            String phrase = rule.getKey();
            if (lowerText.contains(phrase) && seen.add(phrase)) {
                list.add(new AiDto.RewriteSuggestionDto(
                        phrase,
                        rule.getValue()[0],
                        rule.getValue()[1]
                ));
            }
        }

        if (list.isEmpty() && !"SAFE".equals(riskLevel) && riskyTokens != null) {
            for (AiDto.TokenHighlightDto tok : riskyTokens) {
                String cleanTok = tok.token().replaceAll("^[\\p{Punct}]+|[\\p{Punct}]+$", "");
                if (!cleanTok.isBlank() && seen.add(cleanTok.toLowerCase(Locale.ROOT))) {
                    list.add(new AiDto.RewriteSuggestionDto(
                            cleanTok,
                            "(cân nhắc diễn đạt nhẹ nhàng hoặc khách quan hơn)",
                            "Từ '" + cleanTok + "' làm tăng xác suất rủi ro (+" + Math.round(tok.impact_percent()) + "%)"
                    ));
                }
                if (list.size() >= 3) break;
            }
        }
        return list;
    }

    private String buildVerdict(String riskLevel, String targetType, int safetyScore) {
        String target = "REPLY".equalsIgnoreCase(targetType) ? "phản hồi" : "bài viết";
        return switch (riskLevel) {
            case "HIGH_RISK" -> "Nội dung " + target + " có rủi ro cao (" + safetyScore + "/100). Nên chỉnh sửa từ ngữ trước khi đăng.";
            case "CAUTION" -> "Nội dung " + target + " hơi nhạy cảm hoặc vượt ngưỡng (" + safetyScore + "/100). Hãy xem lại gợi ý trước khi đăng.";
            default -> "Nội dung " + target + " an toàn (" + safetyScore + "/100), bạn có thể đăng lên Threads.";
        };
    }
}
