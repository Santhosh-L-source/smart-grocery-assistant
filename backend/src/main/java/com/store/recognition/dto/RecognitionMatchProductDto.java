package com.store.recognition.dto;

import com.store.enums.Unit;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RecognitionMatchProductDto {
    private Long id;
    private String name;
    private String nameTa;
    private String brand;
    private BigDecimal price;
    private BigDecimal stock;
    private Unit unit;
    private Long primaryImageId;
    private String imageUrl;
    private double score;
}
