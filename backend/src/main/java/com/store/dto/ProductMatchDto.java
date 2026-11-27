package com.store.dto;

import com.store.enums.Unit;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProductMatchDto {

    private Long productId;
    private String name;
    private BigDecimal sellingPrice;
    private BigDecimal stockQuantity;
    private Unit unit;
    private String imageUrl;
    private double similarityScore;
    private int confidencePercentage;
}
