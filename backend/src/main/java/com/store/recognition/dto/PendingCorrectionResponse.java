package com.store.recognition.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PendingCorrectionResponse {
    private Long imageId;
    private Long productId;
    private String productName;
    private String contentType;
    private String submittedBy;
    private LocalDateTime createdAt;
}
