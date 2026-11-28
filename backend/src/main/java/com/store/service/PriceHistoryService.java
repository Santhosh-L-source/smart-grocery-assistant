package com.store.service;

import com.store.cache.CacheInvalidationService;
import com.store.dto.PriceHistoryResponse;
import com.store.dto.PriceUpdateRequest;
import com.store.dto.ProductResponse;
import com.store.entity.PriceHistory;
import com.store.entity.Product;
import com.store.entity.User;
import com.store.enums.UpdateSource;
import com.store.exception.ResourceNotFoundException;
import com.store.repository.PriceHistoryRepository;
import com.store.repository.ProductRepository;
import com.store.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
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
public class PriceHistoryService {

    private final PriceHistoryRepository priceHistoryRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final CacheInvalidationService cacheInvalidationService;

    public PriceHistoryService(PriceHistoryRepository priceHistoryRepository,
                               ProductRepository productRepository,
                               UserRepository userRepository) {
        this(priceHistoryRepository, productRepository, userRepository, null);
    }

    @Autowired
    public PriceHistoryService(PriceHistoryRepository priceHistoryRepository,
                               ProductRepository productRepository,
                               UserRepository userRepository,
                               CacheInvalidationService cacheInvalidationService) {
        this.priceHistoryRepository = priceHistoryRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
        this.cacheInvalidationService = cacheInvalidationService;
    }

    @Transactional
    public ProductResponse updatePrice(Long productId, PriceUpdateRequest request, String username) {
        Optional<Product> productOpt = productRepository.findByIdForUpdate(productId);
        if (!productOpt.isPresent()) {
            throw new ResourceNotFoundException("Product", "id", productId);
        }
        Product product = productOpt.get();

        BigDecimal oldPrice = product.getSellingPrice();

        UpdateSource source = UpdateSource.MANUAL;
        if (request.getUpdateSource() != null) {
            try {
                source = UpdateSource.valueOf(request.getUpdateSource().toUpperCase());
            } catch (IllegalArgumentException ignored) {
            }
        }

        String employeeName = username;
        if (username != null) {
            Optional<User> userOpt = userRepository.findByEmployeeId(username);
            if (userOpt.isPresent()) {
                employeeName = userOpt.get().getName();
            }
        }

        PriceHistory history = PriceHistory.builder()
                .product(product)
                .oldPrice(oldPrice)
                .newPrice(request.getNewPrice())
                .updatedBy(employeeName)
                .createdBy(employeeName)
                .updateSource(source)
                .build();
        priceHistoryRepository.save(history);

        product.setSellingPrice(request.getNewPrice());
        productRepository.save(product);

        if (cacheInvalidationService != null) {
            cacheInvalidationService.evictProductAfterCommit(product.getId());
        }

        return toProductResponse(product);
    }

    @Transactional(readOnly = true)
    public Page<PriceHistoryResponse> getProductPriceHistory(Long productId, Pageable pageable) {
        if (!productRepository.existsById(productId)) {
            throw new ResourceNotFoundException("Product", "id", productId);
        }
        Page<PriceHistory> page = priceHistoryRepository.findByProductIdOrderByUpdatedAtDesc(productId, pageable);
        List<PriceHistoryResponse> list = new ArrayList<PriceHistoryResponse>();
        for (PriceHistory h : page.getContent()) {
            list.add(toResponse(h));
        }
        return new PageImpl<PriceHistoryResponse>(list, pageable, page.getTotalElements());
    }

    @Transactional(readOnly = true)
    public Page<PriceHistoryResponse> getAllPriceHistory(Pageable pageable) {
        Page<PriceHistory> page = priceHistoryRepository.findAllByOrderByUpdatedAtDesc(pageable);
        List<PriceHistoryResponse> list = new ArrayList<PriceHistoryResponse>();
        for (PriceHistory h : page.getContent()) {
            list.add(toResponse(h));
        }
        return new PageImpl<PriceHistoryResponse>(list, pageable, page.getTotalElements());
    }

    private PriceHistoryResponse toResponse(PriceHistory history) {
        return PriceHistoryResponse.builder()
                .id(history.getId())
                .productId(history.getProduct().getId())
                .productName(history.getProduct().getName())
                .oldPrice(history.getOldPrice())
                .newPrice(history.getNewPrice())
                .updatedAt(history.getUpdatedAt())
                .updatedBy(history.getUpdatedBy())
                .createdBy(history.getCreatedBy())
                .updateSource(history.getUpdateSource())
                .build();
    }

    private ProductResponse toProductResponse(Product product) {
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
                .active(product.isActive())
                .createdAt(product.getCreatedAt())
                .updatedAt(product.getUpdatedAt())
                .build();
    }
}
