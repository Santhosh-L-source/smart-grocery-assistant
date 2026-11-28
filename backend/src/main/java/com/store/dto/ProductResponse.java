package com.store.dto;

import com.store.enums.Unit;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProductResponse {

    private Long id;
    private String name;
    private String brand;
    private String category;
    private String description;
    private String barcode;
    private String qrCode;
    private BigDecimal sellingPrice;
    private BigDecimal stockQuantity;
    private Unit unit;
    private String imageUrl;
    private Long primaryImageId;
    private int imageCount;
    private boolean active;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
