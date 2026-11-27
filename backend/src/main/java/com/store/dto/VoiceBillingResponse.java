package com.store.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class VoiceBillingResponse {

    private Long productId;
    private String productName;
    private BigDecimal sellingPrice;
    private BigDecimal stockQuantity;
    private BigDecimal quantity;
    private String unit;
    private boolean ambiguous;
    private String message;
    private List<ProductMatch> matches;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ProductMatch {
        private Long id;
        private String name;
        private BigDecimal currentPrice;
        private BigDecimal stockQuantity;
        private String unit;
    }
}
