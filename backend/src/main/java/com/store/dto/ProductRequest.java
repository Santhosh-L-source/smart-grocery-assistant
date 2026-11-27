package com.store.dto;

import com.store.enums.Unit;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProductRequest {

    @NotBlank(message = "Product name is required")
    private String name;

    private String brand;

    private String category;

    private String description;

    private String barcode;

    private String qrCode;

    @NotNull(message = "Selling price is required")
    @DecimalMin(value = "0.01", message = "Selling price must be at least 0.01")
    private BigDecimal sellingPrice;

    @DecimalMin(value = "0", message = "Stock quantity cannot be negative")
    private BigDecimal stockQuantity;

    @NotNull(message = "Unit is required")
    private Unit unit;

    private String imageUrl;
}
