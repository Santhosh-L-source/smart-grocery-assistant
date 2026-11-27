package com.store.controller;

import com.store.dto.ApiResponse;
import com.store.dto.ImageRecognitionRequest;
import com.store.dto.ImageRecognitionResponse;
import com.store.dto.ProductImageResponse;
import com.store.service.FileStorageService;
import com.store.service.ProductRecognitionService;
import org.springframework.core.io.Resource;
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

@RestController
@RequestMapping("/api")
public class RecognitionController {

    private final ProductRecognitionService recognitionService;
    private final FileStorageService fileStorageService;

    public RecognitionController(ProductRecognitionService recognitionService,
                                 FileStorageService fileStorageService) {
        this.recognitionService = recognitionService;
        this.fileStorageService = fileStorageService;
    }

    /**
     * Camera-based image recognition endpoint.
     * Accessible by both STAFF and ADMIN.
     */
    @PostMapping("/recognition/recognize")
    public ResponseEntity<ApiResponse<ImageRecognitionResponse>> recognizeProduct(
            @RequestBody ImageRecognitionRequest request) {
        ImageRecognitionResponse response = recognitionService.recognizeProduct(request);
        return ResponseEntity.ok(ApiResponse.success("Image recognition processed", response));
    }

    /**
     * Re-index all registered product images with the enhanced computer vision embeddings.
     */
    @PostMapping("/recognition/reindex")
    public ResponseEntity<ApiResponse<Integer>> reindexImages() {
        int count = recognitionService.reindexAllProductImages();
        return ResponseEntity.ok(ApiResponse.success("Successfully re-indexed " + count + " product images", count));
    }

    /**
     * Register product reference image using Base64 JSON.
     * Admin only.
     */
    @PostMapping("/products/{id}/images")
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

    /**
     * Upload product reference image via Multipart file upload.
     * Admin only.
     */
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
     * Get all registered reference images for a product.
     */
    @GetMapping("/products/{id}/images")
    public ResponseEntity<ApiResponse<List<ProductImageResponse>>> getProductImages(@PathVariable Long id) {
        List<ProductImageResponse> list = recognitionService.getProductImages(id);
        return ResponseEntity.ok(ApiResponse.success("Product images retrieved", list));
    }

    /**
     * Public / Authenticated image serving endpoint.
     */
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
}
