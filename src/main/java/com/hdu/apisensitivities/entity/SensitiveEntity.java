package com.hdu.apisensitivities.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class SensitiveEntity {
    private SensitiveType type;
    private String originalText;
    private int start;
    private int end;
    private double confidence;
}