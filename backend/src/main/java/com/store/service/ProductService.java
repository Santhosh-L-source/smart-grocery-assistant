package com.store.service;

import com.store.dto.ProductRequest;
import com.store.dto.ProductResponse;
import com.store.entity.Product;
import com.store.exception.DuplicateResourceException;
import com.store.exception.ResourceNotFoundException;
import com.store.repository.ProductRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
public class ProductService {

    private final ProductRepository productRepository;
    private final ProductRecognitionService recognitionService;

    public ProductService(ProductRepository productRepository) {
        this(productRepository, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public ProductService(ProductRepository productRepository, ProductRecognitionService recognitionService) {
        this.productRepository = productRepository;
        this.recognitionService = recognitionService;
    }

    @Transactional
    public ProductResponse createProduct(ProductRequest request) {
        validateUniqueness(request, null);

        Product product = Product.builder()
                .name(request.getName())
                .brand(request.getBrand())
                .category(request.getCategory())
                .description(request.getDescription())
                .barcode(request.getBarcode())
                .qrCode(request.getQrCode())
                .sellingPrice(request.getSellingPrice())
                .stockQuantity(request.getStockQuantity() != null ? request.getStockQuantity() : BigDecimal.ZERO)
                .unit(request.getUnit())
                .imageUrl(request.getImageUrl())
                .active(true)
                .build();

        Product saved = productRepository.save(product);

        if (recognitionService != null && request.getImageUrl() != null && request.getImageUrl().startsWith("data:image")) {
            try {
                recognitionService.addReferenceImage(saved.getId(), request.getImageUrl(), true);
            } catch (Exception ignored) {}
        }

        return toResponse(saved);
    }

    @Transactional
    public ProductResponse updateProduct(Long id, ProductRequest request) {
        Optional<Product> opt = productRepository.findByIdAndActiveTrue(id);
        if (!opt.isPresent()) {
            throw new ResourceNotFoundException("Product", "id", id);
        }
        Product product = opt.get();

        validateUniqueness(request, id);

        product.setName(request.getName());
        product.setBrand(request.getBrand());
        product.setCategory(request.getCategory());
        product.setDescription(request.getDescription());
        product.setBarcode(request.getBarcode());
        product.setQrCode(request.getQrCode());
        product.setSellingPrice(request.getSellingPrice());
        if (request.getStockQuantity() != null) {
            product.setStockQuantity(request.getStockQuantity());
        }
        product.setUnit(request.getUnit());
        if (request.getImageUrl() != null && !request.getImageUrl().startsWith("data:image")) {
            product.setImageUrl(request.getImageUrl());
        }

        Product saved = productRepository.save(product);

        if (recognitionService != null && request.getImageUrl() != null && request.getImageUrl().startsWith("data:image")) {
            try {
                recognitionService.addReferenceImage(saved.getId(), request.getImageUrl(), true);
            } catch (Exception ignored) {}
        }

        return toResponse(saved);
    }

    @Transactional
    public void deactivateProduct(Long id) {
        Optional<Product> opt = productRepository.findByIdAndActiveTrue(id);
        if (!opt.isPresent()) {
            throw new ResourceNotFoundException("Product", "id", id);
        }
        Product product = opt.get();
        product.setActive(false);
        productRepository.save(product);
    }

    @Transactional
    public ProductResponse reactivateProduct(Long id) {
        Optional<Product> opt = productRepository.findById(id);
        if (!opt.isPresent()) {
            throw new ResourceNotFoundException("Product", "id", id);
        }
        Product product = opt.get();
        product.setActive(true);
        Product saved = productRepository.save(product);
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public ProductResponse getProduct(Long id) {
        Optional<Product> opt = productRepository.findByIdAndActiveTrue(id);
        if (!opt.isPresent()) {
            throw new ResourceNotFoundException("Product", "id", id);
        }
        return toResponse(opt.get());
    }

    @Transactional(readOnly = true)
    public Page<ProductResponse> getAllProducts(Pageable pageable) {
        Page<Product> page = productRepository.findByActiveTrue(pageable);
        List<ProductResponse> list = new ArrayList<ProductResponse>();
        for (Product p : page.getContent()) {
            list.add(toResponse(p));
        }
        return new PageImpl<ProductResponse>(list, pageable, page.getTotalElements());
    }

    @Transactional(readOnly = true)
    public Page<ProductResponse> getAllProductsAdmin(Pageable pageable) {
        Page<Product> page = productRepository.findAll(pageable);
        List<ProductResponse> list = new ArrayList<ProductResponse>();
        for (Product p : page.getContent()) {
            list.add(toResponse(p));
        }
        return new PageImpl<ProductResponse>(list, pageable, page.getTotalElements());
    }

    @Transactional(readOnly = true)
    public Page<ProductResponse> searchProducts(String query, Pageable pageable) {
        Page<Product> page = productRepository.search(query, pageable);
        List<ProductResponse> list = new ArrayList<ProductResponse>();
        for (Product p : page.getContent()) {
            list.add(toResponse(p));
        }
        return new PageImpl<ProductResponse>(list, pageable, page.getTotalElements());
    }

    @Transactional(readOnly = true)
    public ProductResponse getByBarcode(String barcode) {
        Optional<Product> opt = productRepository.findByBarcodeAndActiveTrue(barcode);
        if (!opt.isPresent()) {
            throw new ResourceNotFoundException("Product", "barcode", barcode);
        }
        return toResponse(opt.get());
    }

    @Transactional(readOnly = true)
    public ProductResponse getByQrCode(String qrCode) {
        Optional<Product> opt = productRepository.findByQrCodeAndActiveTrue(qrCode);
        if (!opt.isPresent()) {
            throw new ResourceNotFoundException("Product", "qrCode", qrCode);
        }
        return toResponse(opt.get());
    }

    private void validateUniqueness(ProductRequest request, Long excludeId) {
        if (request.getBarcode() != null && !request.getBarcode().trim().isEmpty()) {
            boolean exists = excludeId == null
                    ? productRepository.existsByBarcodeAndActiveTrue(request.getBarcode().trim())
                    : productRepository.existsByBarcodeAndIdNotAndActiveTrue(request.getBarcode().trim(), excludeId);
            if (exists) {
                throw new DuplicateResourceException(
                        "A product with barcode '" + request.getBarcode() + "' already exists");
            }
        }
        if (request.getQrCode() != null && !request.getQrCode().trim().isEmpty()) {
            boolean exists = excludeId == null
                    ? productRepository.existsByQrCodeAndActiveTrue(request.getQrCode().trim())
                    : productRepository.existsByQrCodeAndIdNotAndActiveTrue(request.getQrCode().trim(), excludeId);
            if (exists) {
                throw new DuplicateResourceException(
                        "A product with QR code '" + request.getQrCode() + "' already exists");
            }
        }
    }

    private ProductResponse toResponse(Product product) {
        return ProductResponse.builder()
                .id(product.getId())
                .name(product.getName())
                .brand(product.getBrand())
                .category(product.getCategory())
                .description(product.getDescription())
                .barcode(product.getBarcode())
                .qrCode(product.getQrCode())
                .sellingPrice(product.getSellingPrice())
                .stockQuantity(product.getStockQuantity())
                .unit(product.getUnit())
                .imageUrl(product.getImageUrl())
                .active(product.isActive())
                .createdAt(product.getCreatedAt())
                .updatedAt(product.getUpdatedAt())
                .build();
    }
}
