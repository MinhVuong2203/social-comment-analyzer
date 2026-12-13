package com.social.backend.dto;

import java.util.List;
import java.util.Map;

public class AiDto {

    public record PredictRequest(
            String text
    ) {}

    public record BatchCommentDto(
            String id,
            String text
    ) {}

    public record BatchPredictRequest(
            java.util.List<BatchCommentDto> comments
    ) {}

    public record TaskPredictionDto(
            int label_id,
            String label,
            double confidence,
            Map<String, Double> probabilities
    ) {}

    public record SinglePredictResponse(
            String text,
            String processed_text,
            TaskPredictionDto toxicity,
            TaskPredictionDto hate_speech,
            TaskPredictionDto sentiment
    ) {}

    public record BatchCommentResultDto(
            String id,
            String text,
            String processed_text,
            TaskPredictionDto toxicity,
            TaskPredictionDto hate_speech,
            TaskPredictionDto sentiment
    ) {}

    public record BatchPredictResponse(
            int total,
            java.util.List<BatchCommentResultDto> predictions
    ) {}

    public record NormalizationItemDto(
            String original,
            String normalized,
            String type
    ) {}

    public record TokenHighlightDto(
            String token,
            int start,
            int end,
            double score,
            double impact_percent,
            String role
    ) {}

    public record TaskExplanationDto(
            int label_id,
            String label,
            double confidence,
            Map<String, Double> probabilities,
            String summary,
            List<TokenHighlightDto> highlights,
            List<TokenHighlightDto> top_tokens
    ) {}

    public record ExplainResponse(
            String text,
            String processed_text,
            String method,
            List<NormalizationItemDto> normalizations,
            TaskExplanationDto toxicity,
            TaskExplanationDto hate_speech,
            TaskExplanationDto sentiment
    ) {}

    public record PreCheckRequest(
            String text,
            String targetType
    ) {}

    public record RewriteSuggestionDto(
            String flaggedPhrase,
            String suggestion,
            String reason
    ) {}

    public record PreCheckResponse(
            String text,
            String processedText,
            int safetyScore,
            String riskLevel,
            String verdict,
            boolean exceededUserThreshold,
            List<String> thresholdWarnings,
            List<TokenHighlightDto> riskyTokens,
            List<RewriteSuggestionDto> suggestions,
            ExplainResponse explanation
    ) {}
}
