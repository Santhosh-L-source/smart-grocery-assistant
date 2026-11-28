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
public class RecognitionMatchResponse {
    private String tier; // HIGH, MEDIUM, NONE
    private List<RecognitionMatchProductDto> matches;
    private String model;
    private String message;
    private boolean variantConflict;
}
