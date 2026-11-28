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
public class CorrectionRequest {
    private Long productId;
    private String image;
    private String model;
    private List<VariantEmbeddingDto> embeddings;
}
