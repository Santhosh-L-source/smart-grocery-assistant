package com.store.controller;

import com.store.dto.*;
import com.store.service.AudioNoiseReductionService;
import com.store.service.VoiceService;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/voice")
public class VoiceController {

    private final VoiceService voiceService;
    private final AudioNoiseReductionService noiseReductionService;

    public VoiceController(VoiceService voiceService, AudioNoiseReductionService noiseReductionService) {
        this.voiceService = voiceService;
        this.noiseReductionService = noiseReductionService;
    }

    @PostMapping("/parse")
    public ResponseEntity<ApiResponse<VoiceParseResponse>> parseVoiceCommand(
            @Valid @RequestBody VoiceParseRequest request) {
        VoiceParseResponse response = voiceService.parseVoiceCommand(request);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @PostMapping("/parse-billing")
    public ResponseEntity<ApiResponse<VoiceBillingResponse>> parseBillingVoiceCommand(
            @Valid @RequestBody VoiceParseRequest request) {
        VoiceBillingResponse response = voiceService.parseVoiceBillingCommand(request);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @PostMapping("/parse-product")
    public ResponseEntity<ApiResponse<VoiceProductParseResponse>> parseProductVoiceCommand(
            @Valid @RequestBody VoiceParseRequest request) {
        VoiceProductParseResponse response = voiceService.parseVoiceNewProductCommand(request);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @PostMapping("/confirm-price-update")
    public ResponseEntity<ApiResponse<ProductResponse>> confirmPriceUpdate(
            @Valid @RequestBody VoiceConfirmRequest request,
            Authentication authentication) {
        String username = authentication != null ? authentication.getName() : "system";
        ProductResponse product = voiceService.confirmPriceUpdate(request, username);
        return ResponseEntity.ok(ApiResponse.success("Price updated successfully", product));
    }

    @PostMapping("/reduce-noise")
    public ResponseEntity<byte[]> reduceNoise(@RequestParam("file") MultipartFile file) {
        try {
            byte[] cleaned = noiseReductionService.reduceNoise(file.getBytes());
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_TYPE, "audio/wav")
                    .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"cleaned.wav\"")
                    .body(cleaned);
        } catch (Exception e) {
            return ResponseEntity.badRequest().build();
        }
    }
}
