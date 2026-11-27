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
public class VoiceParseResponse {

    private String productName;
    private BigDecimal newPrice;
    private String unit;
    private String action;
    private Long productId;
    private BigDecimal currentPrice;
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
    }
}
