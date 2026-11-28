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
public class RecognitionMatchRequest {
    private String model;
    private List<List<Float>> frames;
    private String ocrText;
}
