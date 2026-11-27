package com.store.dto;

import com.store.enums.MovementType;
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
public class StockMovementResponse {

    private Long id;
    private Long productId;
    private String productName;
    private MovementType movementType;
    private BigDecimal quantity;
    private String referenceId;
    private String notes;
    private String createdBy;
    private LocalDateTime createdAt;
}
