package com.store.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProductImageResponse {

    private Long id;
    private Long productId;
    private String imagePath;
    private String contentType;
    private String source;
    private boolean approved;
    private boolean isPrimary;
    private String createdBy;
    private LocalDateTime createdAt;
}
