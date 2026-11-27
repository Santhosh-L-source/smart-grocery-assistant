package com.store.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VoiceProductParseResponse {
    private String name;
    private String brand;
    private String category;
    private String description;
    private String barcode;
    private String qrCode;
    private BigDecimal sellingPrice;
    private BigDecimal stockQuantity;
    private String unit;
    private boolean success;
    private String message;
    private String transcript;
}
