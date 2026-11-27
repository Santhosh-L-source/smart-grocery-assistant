package com.store.service;

import com.store.dto.SaleItemRequest;
import com.store.dto.SaleRequest;
import com.store.dto.SaleResponse;
import com.store.entity.Product;
import com.store.entity.SaleItem;
import com.store.enums.MovementType;
import com.store.enums.SaleStatus;
import com.store.enums.Unit;
import com.store.exception.InsufficientStockException;
import com.store.exception.ResourceNotFoundException;
import com.store.repository.ProductRepository;
import com.store.repository.SaleItemRepository;
import com.store.repository.SaleRepository;
import com.store.repository.StockMovementRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class SaleServiceTest {

    @Autowired
    private SaleService saleService;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private SaleRepository saleRepository;

    @Autowired
    private SaleItemRepository saleItemRepository;

    @Autowired
    private StockMovementRepository stockMovementRepository;

    private Product egg;
    private Product milk;

    @BeforeEach
    void setUp() {
        stockMovementRepository.deleteAll();
        saleRepository.deleteAll();
        productRepository.deleteAll();

        egg = productRepository.save(Product.builder()
                .name("Egg")
                .sellingPrice(new BigDecimal("6.00"))
                .stockQuantity(new BigDecimal("100"))
                .unit(Unit.PIECE)
                .active(true)
                .build());

        milk = productRepository.save(Product.builder()
                .name("Green Milk")
                .sellingPrice(new BigDecimal("25.00"))
                .stockQuantity(new BigDecimal("50"))
                .unit(Unit.PACK)
                .active(true)
                .build());
    }

    @Test
    void completeBillingTransaction() {
        SaleRequest request = SaleRequest.builder()
                .items(List.of(
                        SaleItemRequest.builder().productId(egg.getId()).quantity(new BigDecimal("10")).build(),
                        SaleItemRequest.builder().productId(milk.getId()).quantity(new BigDecimal("2")).build()
                ))
                .build();

        SaleResponse sale = saleService.createSale(request);

        assertNotNull(sale.getInvoiceNumber());
        assertEquals(SaleStatus.COMPLETED, sale.getStatus());
        assertEquals(new BigDecimal("110.00"), sale.getTotalAmount());
        assertEquals(new BigDecimal("110.00"), sale.getFinalAmount());
        assertEquals(2, sale.getItems().size());
    }

    @Test
    void reduceStockAfterSuccessfulSale() {
        SaleRequest request = SaleRequest.builder()
                .items(List.of(
                        SaleItemRequest.builder().productId(egg.getId()).quantity(new BigDecimal("10")).build()
                ))
                .build();

        saleService.createSale(request);

        Product updated = productRepository.findById(egg.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("90").compareTo(updated.getStockQuantity()));
    }

    @Test
    void doNotReduceStockAfterFailedSale() {
        SaleRequest request = SaleRequest.builder()
                .items(List.of(
                        SaleItemRequest.builder().productId(egg.getId()).quantity(new BigDecimal("200")).build()
                ))
                .build();

        assertThrows(InsufficientStockException.class, () -> saleService.createSale(request));

        Product updated = productRepository.findById(egg.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("100").compareTo(updated.getStockQuantity()));
    }

    @Test
    void preventSellingMoreThanAvailableStock() {
        SaleRequest request = SaleRequest.builder()
                .items(List.of(
                        SaleItemRequest.builder().productId(egg.getId()).quantity(new BigDecimal("101")).build()
                ))
                .build();

        InsufficientStockException ex = assertThrows(
                InsufficientStockException.class, () -> saleService.createSale(request));
        assertTrue(ex.getMessage().contains("Egg"));
    }

    @Test
    void saveActualSellingPriceInSaleItems() {
        SaleRequest request = SaleRequest.builder()
                .items(List.of(
                        SaleItemRequest.builder().productId(egg.getId()).quantity(new BigDecimal("10")).build()
                ))
                .build();

        SaleResponse sale = saleService.createSale(request);

        assertEquals(new BigDecimal("6.00"), sale.getItems().get(0).getUnitPrice());
        assertEquals(new BigDecimal("60.00"), sale.getItems().get(0).getSubtotal());
        assertEquals("Egg", sale.getItems().get(0).getProductName());
    }

    @Test
    void historicalPriceSnapshotRemainsUnchangedAfterPriceUpdate() {
        SaleRequest request = SaleRequest.builder()
                .items(List.of(
                        SaleItemRequest.builder().productId(egg.getId()).quantity(new BigDecimal("10")).build()
                ))
                .build();
        SaleResponse sale = saleService.createSale(request);

        assertEquals(new BigDecimal("6.00"), sale.getItems().get(0).getUnitPrice());
        assertEquals(new BigDecimal("60.00"), sale.getItems().get(0).getSubtotal());

        egg.setSellingPrice(new BigDecimal("7.00"));
        productRepository.save(egg);

        SaleResponse oldSale = saleService.getSale(sale.getId());
        assertEquals(new BigDecimal("6.00"), oldSale.getItems().get(0).getUnitPrice());
        assertEquals(new BigDecimal("60.00"), oldSale.getItems().get(0).getSubtotal());
        assertEquals("Egg", oldSale.getItems().get(0).getProductName());

        Product updatedProduct = productRepository.findById(egg.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("7.00").compareTo(updatedProduct.getSellingPrice()));
    }

    @Test
    void saleWithDiscount() {
        SaleRequest request = SaleRequest.builder()
                .items(List.of(
                        SaleItemRequest.builder().productId(egg.getId()).quantity(new BigDecimal("10")).build()
                ))
                .discount(new BigDecimal("5.00"))
                .build();

        SaleResponse sale = saleService.createSale(request);

        assertEquals(new BigDecimal("60.00"), sale.getTotalAmount());
        assertEquals(new BigDecimal("5.00"), sale.getDiscount());
        assertEquals(new BigDecimal("55.00"), sale.getFinalAmount());
    }

    @Test
    void handleUnknownProductInSale() {
        SaleRequest request = SaleRequest.builder()
                .items(List.of(
                        SaleItemRequest.builder().productId(99999L).quantity(new BigDecimal("1")).build()
                ))
                .build();

        assertThrows(ResourceNotFoundException.class, () -> saleService.createSale(request));
    }

    @Test
    void exactPhase4Scenario_HistoricalPriceSnapshotIntegrationTest() {
        // Step 1: Create a product (Egg, Selling Price: 9, Stock: 100)
        Product testEgg = productRepository.save(Product.builder()
                .name("Egg")
                .sellingPrice(new BigDecimal("9.00"))
                .stockQuantity(new BigDecimal("100"))
                .unit(Unit.PIECE)
                .active(true)
                .build());

        // Step 2: Create a sale (10 eggs, Unit Price: 9, Expected Subtotal: 90)
        SaleRequest request = SaleRequest.builder()
                .items(List.of(
                        SaleItemRequest.builder().productId(testEgg.getId()).quantity(new BigDecimal("10")).build()
                ))
                .build();
        SaleResponse sale = saleService.createSale(request);
        assertNotNull(sale.getInvoiceNumber());
        assertEquals(new BigDecimal("90.00"), sale.getTotalAmount());
        assertEquals(new BigDecimal("90.00"), sale.getFinalAmount());

        // Step 3: Verify the sale_items database record directly via repository
        List<SaleItem> dbItems = saleItemRepository.findBySaleId(sale.getId());
        assertEquals(1, dbItems.size());
        SaleItem dbItem = dbItems.get(0);
        assertEquals(testEgg.getId(), dbItem.getProduct().getId(), "Product ID must match");
        assertEquals("Egg", dbItem.getProductNameSnapshot(), "Product Name Snapshot must be 'Egg'");
        assertEquals(0, new BigDecimal("10").compareTo(dbItem.getQuantity()), "Quantity must be 10");
        assertEquals(0, new BigDecimal("9.00").compareTo(dbItem.getUnitPriceSnapshot()), "Unit Price Snapshot must be 9.00");
        assertEquals(0, new BigDecimal("90.00").compareTo(dbItem.getSubtotal()), "Subtotal must be 90.00");

        // Step 4: Change the current Egg price from 9 to 10
        testEgg.setSellingPrice(new BigDecimal("10.00"));
        productRepository.save(testEgg);

        // Verify products table now contains 10.00
        Product refreshedEgg = productRepository.findById(testEgg.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("10.00").compareTo(refreshedEgg.getSellingPrice()));

        // Step 5: Retrieve the previous invoice by ID
        SaleResponse previousSaleById = saleService.getSale(sale.getId());
        assertEquals(1, previousSaleById.getItems().size());
        var itemById = previousSaleById.getItems().get(0);
        assertEquals("Egg", itemById.getProductName());
        assertEquals(0, new BigDecimal("10").compareTo(itemById.getQuantity()));
        assertEquals(0, new BigDecimal("9.00").compareTo(itemById.getUnitPrice()), "Invoice MUST retain historical price 9.00");
        assertNotEquals(0, new BigDecimal("10.00").compareTo(itemById.getUnitPrice()), "Invoice must NEVER display updated 10.00");
        assertEquals(0, new BigDecimal("90.00").compareTo(itemById.getSubtotal()));
        assertEquals(0, new BigDecimal("90.00").compareTo(previousSaleById.getTotalAmount()));

        // Step 5b: Retrieve by Invoice Number
        SaleResponse previousSaleByInvoice = saleService.getSaleByInvoice(sale.getInvoiceNumber());
        var itemByInvoice = previousSaleByInvoice.getItems().get(0);
        assertEquals(0, new BigDecimal("9.00").compareTo(itemByInvoice.getUnitPrice()));
        assertEquals(0, new BigDecimal("90.00").compareTo(itemByInvoice.getSubtotal()));
    }

    @Test
    void exactPhase5Scenario_InventoryAndLockingIntegrationTest() {
        // Initial stock: 100 eggs
        Product testEgg = productRepository.save(Product.builder()
                .name("Egg")
                .sellingPrice(new BigDecimal("9.00"))
                .stockQuantity(new BigDecimal("100"))
                .unit(Unit.PIECE)
                .active(true)
                .build());

        // Step 1: Complete a sale of 10 eggs -> Expected stock: 90
        saleService.createSale(SaleRequest.builder()
                .items(List.of(SaleItemRequest.builder().productId(testEgg.getId()).quantity(new BigDecimal("10")).build()))
                .build());
        Product stockAfter10 = productRepository.findById(testEgg.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("90").compareTo(stockAfter10.getStockQuantity()));

        // Step 2: Sell another 5 eggs -> Expected stock: 85
        saleService.createSale(SaleRequest.builder()
                .items(List.of(SaleItemRequest.builder().productId(testEgg.getId()).quantity(new BigDecimal("5")).build()))
                .build());
        Product stockAfter5 = productRepository.findById(testEgg.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("85").compareTo(stockAfter5.getStockQuantity()));

        // Step 3: Attempt to sell 100 eggs -> Must fail
        SaleRequest oversellRequest = SaleRequest.builder()
                .items(List.of(SaleItemRequest.builder().productId(testEgg.getId()).quantity(new BigDecimal("100")).build()))
                .build();
        assertThrows(InsufficientStockException.class, () -> saleService.createSale(oversellRequest));

        // Step 4: Stock must remain 85
        Product stockAfterFailed = productRepository.findById(testEgg.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("85").compareTo(stockAfterFailed.getStockQuantity()));

        // Step 5: Verify stock movements recorded: exactly 2 sales
        var movements = stockMovementRepository.findByProductIdOrderByCreatedAtDesc(
                testEgg.getId(), org.springframework.data.domain.PageRequest.of(0, 10));
        assertEquals(2, movements.getTotalElements());
        movements.getContent().forEach(m -> assertEquals(MovementType.SALE, m.getMovementType()));
    }

    @Test
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void testConcurrentBillingPessimisticLocking_StockCannotBeNegative() throws Exception {
        // Product with stock = 10 (committed to DB so child threads can access it)
        Product limitedProduct = productRepository.save(Product.builder()
                .name("Limited Item")
                .sellingPrice(new BigDecimal("10.00"))
                .stockQuantity(new BigDecimal("10"))
                .unit(Unit.PIECE)
                .active(true)
                .build());

        final Long prodId = limitedProduct.getId();
        int threads = 2;
        java.util.concurrent.ExecutorService executor = java.util.concurrent.Executors.newFixedThreadPool(threads);
        java.util.concurrent.CountDownLatch readyLatch = new java.util.concurrent.CountDownLatch(threads);
        java.util.concurrent.CountDownLatch startLatch = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicInteger successCount = new java.util.concurrent.atomic.AtomicInteger(0);
        java.util.concurrent.atomic.AtomicInteger failureCount = new java.util.concurrent.atomic.AtomicInteger(0);
        java.util.List<Throwable> exceptions = new java.util.concurrent.CopyOnWriteArrayList<>();

        for (int i = 0; i < threads; i++) {
            executor.submit(() -> {
                readyLatch.countDown();
                try {
                    startLatch.await();
                    // Each thread tries to buy 8 items (total requested = 16, stock = 10)
                    saleService.createSale(SaleRequest.builder()
                            .items(List.of(SaleItemRequest.builder().productId(prodId).quantity(new BigDecimal("8")).build()))
                            .build());
                    successCount.incrementAndGet();
                } catch (InsufficientStockException e) {
                    failureCount.incrementAndGet();
                } catch (Throwable e) {
                    exceptions.add(e);
                    failureCount.incrementAndGet();
                }
            });
        }

        readyLatch.await();
        startLatch.countDown();
        executor.shutdown();
        boolean finished = executor.awaitTermination(10, java.util.concurrent.TimeUnit.SECONDS);
        assertTrue(finished, "Concurrent tasks should finish within timeout");
        assertTrue(exceptions.isEmpty(), "Unexpected exceptions: " + exceptions);

        // Exactly one should succeed and one should fail
        assertEquals(1, successCount.get(), "Exactly one sale should succeed");
        assertEquals(1, failureCount.get(), "The competing sale must fail with InsufficientStock");

        // Stock must be exactly 2 (10 - 8), NOT negative
        Product finalProduct = productRepository.findById(prodId).orElseThrow();
        assertEquals(0, new BigDecimal("2").compareTo(finalProduct.getStockQuantity()), "Stock must never become negative");

        // Clean up in proper referential integrity order
        stockMovementRepository.deleteAll();
        saleRepository.deleteAll();
        productRepository.deleteById(prodId);
    }
}
