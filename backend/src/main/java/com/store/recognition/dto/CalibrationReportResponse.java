package com.store.recognition.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CalibrationReportResponse {
    private int totalProductsEvaluated;
    private int totalEmbeddingsEvaluated;
    private double averageSameProductSimilarity;
    private double averageDifferentProductSimilarity;
    private double top1Accuracy;
    private double recommendedHighThreshold;
    private double recommendedLowThreshold;
    private String note;
    private List<CalibrationProductResult> products;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class CalibrationProductResult {
        private Long productId;
        private String productName;
        private int approvedImageCount;
        private int embeddingCount;
        private double avgIntraProductScore;
        private double maxInterProductScore;
        private boolean readyForScanning;
    }
}
