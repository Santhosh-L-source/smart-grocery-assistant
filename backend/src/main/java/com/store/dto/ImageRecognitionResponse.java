package com.store.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ImageRecognitionResponse {

    private boolean matchFound;
    private String confidenceLevel; // "HIGH", "MEDIUM", "LOW"
    private ProductMatchDto bestMatch;
    private List<ProductMatchDto> topMatches;
    private String message;
}
