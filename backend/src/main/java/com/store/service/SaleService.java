package com.store.service;

import com.store.cache.CacheInvalidationService;
import com.store.dto.*;
import com.store.entity.Product;
import com.store.entity.Sale;
import com.store.entity.SaleItem;
import com.store.entity.StockMovement;
import com.store.entity.User;
import com.store.enums.MovementType;
import com.store.enums.SaleStatus;
import com.store.exception.InsufficientStockException;
import com.store.exception.ResourceNotFoundException;
import com.store.repository.ProductRepository;
import com.store.repository.SaleRepository;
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
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class SaleService {

    private final SaleRepository saleRepository;
    private final ProductRepository productRepository;
    private final StockMovementRepository stockMovementRepository;
    private final UserRepository userRepository;
    private final CacheInvalidationService cacheInvalidationService;
    private final AtomicLong invoiceCounter = new AtomicLong(System.currentTimeMillis());

    public SaleService(SaleRepository saleRepository, ProductRepository productRepository,
                       StockMovementRepository stockMovementRepository, UserRepository userRepository) {
        this(saleRepository, productRepository, stockMovementRepository, userRepository, null);
    }

    @Autowired
    public SaleService(SaleRepository saleRepository, ProductRepository productRepository,
                       StockMovementRepository stockMovementRepository, UserRepository userRepository,
                       CacheInvalidationService cacheInvalidationService) {
        this.saleRepository = saleRepository;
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
    public SaleResponse createSale(SaleRequest request) {
        String employeeName = resolveCurrentEmployeeName();

        Sale sale = Sale.builder()
                .invoiceNumber(generateInvoiceNumber())
                .items(new ArrayList<SaleItem>())
                .discount(request.getDiscount() != null ? request.getDiscount() : BigDecimal.ZERO)
                .createdBy(employeeName)
                .build();

        BigDecimal totalAmount = BigDecimal.ZERO;

        for (SaleItemRequest itemReq : request.getItems()) {
            Optional<Product> productOpt = productRepository.findByIdForUpdate(itemReq.getProductId());
            if (!productOpt.isPresent()) {
                throw new ResourceNotFoundException("Product", "id", itemReq.getProductId());
            }
            Product product = productOpt.get();

            if (product.getStockQuantity() != null && product.getStockQuantity().compareTo(BigDecimal.ZERO) > 0) {
                if (product.getStockQuantity().compareTo(itemReq.getQuantity()) < 0) {
                    throw new InsufficientStockException(
                            "Insufficient stock for '" + product.getName() + "'. Available: " +
                                    product.getStockQuantity() + ", Requested: " + itemReq.getQuantity());
                }
                product.setStockQuantity(product.getStockQuantity().subtract(itemReq.getQuantity()));
            } else if (product.getStockQuantity() == null) {
                product.setStockQuantity(BigDecimal.ZERO);
            }

            BigDecimal subtotal = product.getSellingPrice()
                    .multiply(itemReq.getQuantity())
                    .setScale(2, RoundingMode.HALF_UP);

            SaleItem saleItem = SaleItem.builder()
                    .sale(sale)
                    .product(product)
                    .productNameSnapshot(product.getName())
                    .unitSnapshot(product.getUnit().name())
                    .quantity(itemReq.getQuantity())
                    .unitPriceSnapshot(product.getSellingPrice())
                    .subtotal(subtotal)
                    .build();

            sale.getItems().add(saleItem);
            totalAmount = totalAmount.add(subtotal);

            productRepository.save(product);

            stockMovementRepository.save(StockMovement.builder()
                    .product(product)
                    .movementType(MovementType.SALE)
                    .quantity(itemReq.getQuantity())
                    .referenceId(sale.getInvoiceNumber())
                    .notes("Sale")
                    .createdBy(employeeName)
                    .build());
        }

        sale.setTotalAmount(totalAmount);
        BigDecimal discount = sale.getDiscount() != null ? sale.getDiscount() : BigDecimal.ZERO;
        sale.setFinalAmount(totalAmount.subtract(discount).max(BigDecimal.ZERO));
        sale.setStatus(SaleStatus.COMPLETED);

        Sale saved = saleRepository.save(sale);

        if (cacheInvalidationService != null) {
            List<Long> affectedIds = new ArrayList<Long>();
            for (SaleItemRequest itemReq : request.getItems()) {
                affectedIds.add(itemReq.getProductId());
            }
            cacheInvalidationService.evictSaleAfterCommit(affectedIds, LocalDate.now());
        }

        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public SaleResponse getSale(Long id) {
        Optional<Sale> saleOpt = saleRepository.findById(id);
        if (!saleOpt.isPresent()) {
            throw new ResourceNotFoundException("Sale", "id", id);
        }
        return toResponse(saleOpt.get());
    }

    @Transactional(readOnly = true)
    public SaleResponse getSaleByInvoice(String invoiceNumber) {
        Optional<Sale> saleOpt = saleRepository.findByInvoiceNumber(invoiceNumber);
        if (!saleOpt.isPresent()) {
            throw new ResourceNotFoundException("Sale", "invoiceNumber", invoiceNumber);
        }
        return toResponse(saleOpt.get());
    }

    @Transactional(readOnly = true)
    public Page<SaleResponse> getAllSales(Pageable pageable) {
        Page<Sale> page = saleRepository.findAllByOrderByCreatedAtDesc(pageable);
        List<SaleResponse> list = new ArrayList<SaleResponse>();
        for (Sale s : page.getContent()) {
            list.add(toResponse(s));
        }
        return new PageImpl<SaleResponse>(list, pageable, page.getTotalElements());
    }

    @Transactional(readOnly = true)
    public Page<SaleResponse> getSalesByDate(LocalDate date, Pageable pageable) {
        LocalDateTime start = date.atStartOfDay();
        LocalDateTime end = date.plusDays(1).atStartOfDay();
        Page<Sale> page = saleRepository.findByDateRange(start, end, pageable);
        List<SaleResponse> list = new ArrayList<SaleResponse>();
        for (Sale s : page.getContent()) {
            list.add(toResponse(s));
        }
        return new PageImpl<SaleResponse>(list, pageable, page.getTotalElements());
    }

    private String generateInvoiceNumber() {
        String datePart = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        return "INV-" + datePart + "-" + invoiceCounter.incrementAndGet() % 100000;
    }

    private SaleResponse toResponse(Sale sale) {
        List<SaleItemResponse> items = new ArrayList<SaleItemResponse>();
        if (sale.getItems() != null) {
            for (SaleItem item : sale.getItems()) {
                items.add(SaleItemResponse.builder()
                        .id(item.getId())
                        .productId(item.getProduct().getId())
                        .productName(item.getProductNameSnapshot())
                        .unit(item.getUnitSnapshot())
                        .quantity(item.getQuantity())
                        .unitPrice(item.getUnitPriceSnapshot())
                        .subtotal(item.getSubtotal())
                        .build());
            }
        }

        return SaleResponse.builder()
                .id(sale.getId())
                .invoiceNumber(sale.getInvoiceNumber())
                .totalAmount(sale.getTotalAmount())
                .discount(sale.getDiscount())
                .finalAmount(sale.getFinalAmount())
                .status(sale.getStatus())
                .items(items)
                .createdBy(sale.getCreatedBy())
                .createdAt(sale.getCreatedAt())
                .build();
    }
}
