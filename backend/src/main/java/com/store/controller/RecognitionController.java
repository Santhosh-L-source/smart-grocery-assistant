package com.store.controller;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.store.dto.ApiResponse;
import com.store.dto.ImageRecognitionRequest;
import com.store.dto.ImageRecognitionResponse;
import com.store.dto.ProductImageResponse;
import com.store.recognition.RecognitionModuleService;
import com.store.recognition.dto.*;
import com.store.service.FileStorageService;
import com.store.service.ProductRecognitionService;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.MalformedURLException;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping("/api")
public class RecognitionController {

    private final ProductRecognitionService recognitionService;
    private final RecognitionModuleService recognitionModuleService;
    private final FileStorageService fileStorageService;
    private final ObjectMapper objectMapper;

    public RecognitionController(
            ProductRecognitionService recognitionService,
            RecognitionModuleService recognitionModuleService,
            FileStorageService fileStorageService,
            ObjectMapper objectMapper) {
        this.recognitionService = recognitionService;
        this.recognitionModuleService = recognitionModuleService;
        this.fileStorageService = fileStorageService;
        this.objectMapper = objectMapper;
    }

    /**
     * CLIP + pgvector multi-frame image recognition endpoint.
     * Accessible by any logged-in user (STAFF & ADMIN).
     */
    @PostMapping("/recognition/match")
    public ResponseEntity<ApiResponse<RecognitionMatchResponse>> matchProductFrames(
            @RequestBody RecognitionMatchRequest request) {
        RecognitionMatchResponse response = recognitionModuleService.matchFrames(request);
        return ResponseEntity.ok(ApiResponse.success(response.getMessage(), response));
    }

    /**
     * Legacy camera-based image recognition endpoint (kept for backward compatibility).
     */
    @PostMapping("/recognition/recognize")
    public ResponseEntity<ApiResponse<ImageRecognitionResponse>> recognizeProduct(
            @RequestBody ImageRecognitionRequest request) {
        ImageRecognitionResponse response = recognitionService.recognizeProduct(request);
        return ResponseEntity.ok(ApiResponse.success("Image recognition processed", response));
    }

    @PostMapping("/recognition/reindex")
    public ResponseEntity<ApiResponse<Integer>> reindexImages() {
        int count = recognitionService.reindexAllProductImages();
        return ResponseEntity.ok(ApiResponse.success("Successfully re-indexed " + count + " product images", count));
    }

    /**
     * Enroll product image with multipart file + CLIP variant embeddings JSON.
     * ADMIN only.
     */
    @PostMapping(value = "/products/{id}/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<ProductImageResponse>> enrollProductImageMultipart(
            @PathVariable Long id,
            @RequestPart(value = "file", required = false) MultipartFile file,
            @RequestPart(value = "image", required = false) MultipartFile imagePart,
            @RequestParam("embeddings") String embeddingsJson,
            @RequestParam(value = "model", defaultValue = "Xenova/clip-vit-base-patch32") String model,
            @RequestParam(value = "isPrimary", defaultValue = "false") boolean isPrimary) throws IOException {

        MultipartFile upload = file != null ? file : imagePart;
        List<VariantEmbeddingDto> embeddings = objectMapper.readValue(
                embeddingsJson, new TypeReference<List<VariantEmbeddingDto>>() {});

        ProductImageResponse response = recognitionModuleService.enrollMultipartImage(
                id, upload, embeddings, model, isPrimary);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Product image enrolled with embeddings", response));
    }

    /**
     * Legacy Base64 JSON product image registration.
     * ADMIN only.
     */
    @PostMapping(value = "/products/{id}/images", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<ProductImageResponse>> addProductImage(
            @PathVariable Long id,
            @RequestBody Map<String, Object> body) throws IOException {
        String base64Data = (String) body.get("imageBase64");
        if (base64Data == null || base64Data.trim().isEmpty()) {
            base64Data = (String) body.get("imageUrl");
        }
        boolean isPrimary = body.get("isPrimary") instanceof Boolean
                ? (Boolean) body.get("isPrimary")
                : true;

        ProductImageResponse response = recognitionService.addReferenceImage(id, base64Data, isPrimary);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Product reference image registered with embedding", response));
    }

    @PostMapping("/products/{id}/images/upload")
    public ResponseEntity<ApiResponse<ProductImageResponse>> uploadProductImageFile(
            @PathVariable Long id,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "isPrimary", defaultValue = "true") boolean isPrimary) throws IOException {
        byte[] bytes = file.getBytes();
        String base64 = Base64.getEncoder().encodeToString(bytes);
        ProductImageResponse response = recognitionService.addReferenceImage(id, base64, isPrimary);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Product reference image uploaded and embedded", response));
    }

    /**
     * Get all approved reference images for a product.
     */
    @GetMapping("/products/{id}/images")
    public ResponseEntity<ApiResponse<List<ProductImageResponse>>> getProductImages(@PathVariable Long id) {
        List<ProductImageResponse> list = recognitionModuleService.getApprovedProductImages(id);
        return ResponseEntity.ok(ApiResponse.success("Product images retrieved", list));
    }

    /**
     * Serve stored BYTEA image (thumb or full) with Content-Type, ETag, and private Cache-Control.
     */
    @GetMapping("/images/{imageId}")
    public ResponseEntity<byte[]> getStoredImage(
            @PathVariable Long imageId,
            @RequestParam(value = "size", defaultValue = "thumb") String size,
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch) {
        RecognitionModuleService.ImagePayload payload = recognitionModuleService.getImagePayload(imageId, size);
        return buildImageResponse(payload, ifNoneMatch);
    }

    /**
     * Serve primary approved image for a product with Content-Type, ETag, and private Cache-Control.
     */
    @GetMapping("/products/{id}/primary-image")
    public ResponseEntity<byte[]> getPrimaryImage(
            @PathVariable Long id,
            @RequestParam(value = "size", defaultValue = "thumb") String size,
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch) {
        RecognitionModuleService.ImagePayload payload = recognitionModuleService.getPrimaryImagePayload(id, size);
        return buildImageResponse(payload, ifNoneMatch);
    }

    /**
     * Delete a product image and its embeddings. ADMIN only.
     */
    @DeleteMapping("/products/{id}/images/{imageId}")
    public ResponseEntity<ApiResponse<Void>> deleteProductImage(
            @PathVariable Long id,
            @PathVariable Long imageId) {
        recognitionModuleService.deleteProductImage(id, imageId);
        return ResponseEntity.ok(ApiResponse.success("Product image deleted successfully", null));
    }

    /**
     * Submit a staff image correction (saved with approved=false, source=CORRECTION).
     */
    @PostMapping("/recognition/corrections")
    public ResponseEntity<ApiResponse<ProductImageResponse>> submitCorrection(
            @RequestBody CorrectionRequest request) {
        ProductImageResponse saved = recognitionModuleService.submitCorrection(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Correction submitted for admin approval", saved));
    }

    /**
     * List pending photo corrections. ADMIN only.
     */
    @GetMapping("/recognition/corrections/pending")
    public ResponseEntity<ApiResponse<List<PendingCorrectionResponse>>> getPendingCorrections() {
        List<PendingCorrectionResponse> pending = recognitionModuleService.getPendingCorrections();
        return ResponseEntity.ok(ApiResponse.success("Pending corrections retrieved", pending));
    }

    /**
     * Approve a pending photo correction. ADMIN only.
     */
    @PostMapping("/recognition/corrections/{id}/approve")
    public ResponseEntity<ApiResponse<ProductImageResponse>> approveCorrection(@PathVariable Long id) {
        ProductImageResponse approved = recognitionModuleService.approveCorrection(id);
        return ResponseEntity.ok(ApiResponse.success("Correction approved", approved));
    }

    /**
     * Reject a pending photo correction. ADMIN only.
     */
    @PostMapping("/recognition/corrections/{id}/reject")
    public ResponseEntity<ApiResponse<Void>> rejectCorrection(@PathVariable Long id) {
        recognitionModuleService.rejectCorrection(id);
        return ResponseEntity.ok(ApiResponse.success("Correction rejected and removed", null));
    }

    /**
     * Hold-out calibration evaluation across enrolled products. ADMIN only.
     */
    @GetMapping("/recognition/calibration")
    public ResponseEntity<ApiResponse<CalibrationReportResponse>> runCalibration() {
        CalibrationReportResponse report = recognitionModuleService.runCalibration();
        return ResponseEntity.ok(ApiResponse.success("Calibration evaluation completed", report));
    }

    @GetMapping("/uploads/{filename:.+}")
    public ResponseEntity<Resource> serveImage(@PathVariable String filename) {
        try {
            Resource resource = fileStorageService.loadAsResource(filename);
            if (resource == null || !resource.exists()) {
                return ResponseEntity.notFound().build();
            }

            String contentType = "image/jpeg";
            if (filename.toLowerCase().endsWith(".png")) {
                contentType = "image/png";
            } else if (filename.toLowerCase().endsWith(".webp")) {
                contentType = "image/webp";
            }

            return ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType(contentType))
                    .header(HttpHeaders.CACHE_CONTROL, "max-age=86400, public")
                    .body(resource);
        } catch (MalformedURLException e) {
            return ResponseEntity.badRequest().build();
        }
    }

    private ResponseEntity<byte[]> buildImageResponse(
            RecognitionModuleService.ImagePayload payload,
            String ifNoneMatch) {
        CacheControl cacheControl = CacheControl.maxAge(86400, TimeUnit.SECONDS).cachePrivate();
        if (ifNoneMatch != null && ifNoneMatch.equals(payload.getETag())) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED)
                    .eTag(payload.getETag())
                    .cacheControl(cacheControl)
                    .build();
        }
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(payload.getContentType()))
                .eTag(payload.getETag())
                .cacheControl(cacheControl)
                .body(payload.getBytes());
    }
}
