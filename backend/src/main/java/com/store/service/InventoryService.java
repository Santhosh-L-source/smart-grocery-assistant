package com.store.service;

import com.store.cache.CacheInvalidationService;
import com.store.dto.InventoryAdjustRequest;
import com.store.dto.ProductResponse;
import com.store.dto.StockMovementResponse;
import com.store.entity.Product;
import com.store.entity.StockMovement;
import com.store.entity.User;
import com.store.enums.MovementType;
import com.store.exception.InsufficientStockException;
import com.store.exception.ResourceNotFoundException;
import com.store.repository.ProductRepository;
import com.store.repository.StockMovementRepository;
import com.store.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
public class InventoryService {

    private final ProductRepository productRepository;
    private final StockMovementRepository stockMovementRepository;
    private final UserRepository userRepository;
    private final CacheInvalidationService cacheInvalidationService;

    public InventoryService(ProductRepository productRepository,
                            StockMovementRepository stockMovementRepository,
                            UserRepository userRepository) {
        this(productRepository, stockMovementRepository, userRepository, null);
    }

    @Autowired
    public InventoryService(ProductRepository productRepository,
                            StockMovementRepository stockMovementRepository,
                            UserRepository userRepository,
                            CacheInvalidationService cacheInvalidationService) {
        this.productRepository = productRepository;
        this.stockMovementRepository = stockMovementRepository;
        this.userRepository = userRepository;
        this.cacheInvalidationService = cacheInvalidationService;
    }

    private String resolveCurrentEmployeeName() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated()) {
            String empId = auth.getName();
            Optional<User> userOpt = userRepository.findByEmployeeId(empId);
            if (userOpt.isPresent()) {
                return userOpt.get().getName();
            }
            return empId;
        }
        return "System";
    }

    @Transactional
    public ProductResponse adjustStock(InventoryAdjustRequest request) {
        Optional<Product> productOpt = productRepository.findByIdForUpdate(request.getProductId());
        if (!productOpt.isPresent()) {
            throw new ResourceNotFoundException("Product", "id", request.getProductId());
        }
        Product product = productOpt.get();

        BigDecimal newQuantity;

        if (request.getMovementType() == MovementType.PURCHASE || request.getMovementType() == MovementType.RETURN) {
            newQuantity = product.getStockQuantity().add(request.getQuantity());
        } else if (request.getMovementType() == MovementType.ADJUSTMENT) {
            newQuantity = request.getQuantity();
        } else {
            throw new IllegalArgumentException("Use billing to record sales");
        }

        if (newQuantity.compareTo(BigDecimal.ZERO) < 0) {
            throw new InsufficientStockException("Stock cannot be negative");
        }

        product.setStockQuantity(newQuantity);
        productRepository.save(product);

        String employeeName = resolveCurrentEmployeeName();

        stockMovementRepository.save(StockMovement.builder()
                .product(product)
                .movementType(request.getMovementType())
                .quantity(request.getQuantity())
                .notes(request.getNotes())
                .createdBy(employeeName)
                .build());

        if (cacheInvalidationService != null) {
            cacheInvalidationService.evictStockChangeAfterCommit(product.getId());
        }

        return toProductResponse(product);
    }

    @Transactional(readOnly = true)
    public Page<StockMovementResponse> getMovements(Long productId, Pageable pageable) {
        Page<StockMovement> page = stockMovementRepository.findByProductIdOrderByCreatedAtDesc(productId, pageable);
        List<StockMovementResponse> list = new ArrayList<StockMovementResponse>();
        for (StockMovement m : page.getContent()) {
            list.add(toResponse(m));
        }
        return new PageImpl<StockMovementResponse>(list, pageable, page.getTotalElements());
    }

    private StockMovementResponse toResponse(StockMovement movement) {
        return StockMovementResponse.builder()
                .id(movement.getId())
                .productId(movement.getProduct().getId())
                .productName(movement.getProduct().getName())
                .movementType(movement.getMovementType())
                .quantity(movement.getQuantity())
                .referenceId(movement.getReferenceId())
                .notes(movement.getNotes())
                .createdBy(movement.getCreatedBy())
                .createdAt(movement.getCreatedAt())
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
