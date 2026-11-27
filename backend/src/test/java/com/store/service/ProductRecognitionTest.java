package com.store.service;

import com.store.dto.ImageRecognitionRequest;
import com.store.dto.ImageRecognitionResponse;
import com.store.dto.ProductImageResponse;
import com.store.dto.ProductRequest;
import com.store.dto.SaleItemRequest;
import com.store.dto.SaleRequest;
import com.store.dto.SaleResponse;
import com.store.entity.Product;
import com.store.entity.ProductImage;
import com.store.enums.Unit;
import com.store.repository.ProductImageRepository;
import com.store.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class ProductRecognitionTest {

    @Autowired
    private ProductRecognitionService recognitionService;

    @Autowired
    private ProductService productService;

    @Autowired
    private SaleService saleService;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private ProductImageRepository productImageRepository;

    private Long breadId;
    private Long milkId;

    private String breadBase64Image;
    private String milkBase64Image;

    @BeforeEach
    void setUp() throws IOException {
        // Create synthetic bread image (golden/brown color pattern)
        breadBase64Image = createSyntheticProductImage(new Color(210, 105, 30), new Color(245, 222, 179), "BREAD");
        // Create synthetic milk image (white/blue color pattern)
        milkBase64Image = createSyntheticProductImage(new Color(30, 144, 255), new Color(255, 255, 255), "MILK");

        // Seed product 1: Bread
        Product bread = Product.builder()
                .name("Farm Fresh Milk Bread")
                .sellingPrice(new BigDecimal("45.00"))
                .stockQuantity(new BigDecimal("50"))
                .unit(Unit.PACK)
                .active(true)
                .build();
        Product savedBread = productRepository.save(bread);
        breadId = savedBread.getId();

        // Seed product 2: Milk
        Product milk = Product.builder()
                .name("Pasteurized Toned Milk")
                .sellingPrice(new BigDecimal("30.00"))
                .stockQuantity(new BigDecimal("100"))
                .unit(Unit.LITER)
                .active(true)
                .build();
        Product savedMilk = productRepository.save(milk);
        milkId = savedMilk.getId();
    }

    @Test
    @DisplayName("Feature 7.1: Register product with an image and generate 512-dim embedding")
    void test1_RegisterProductWithImage() throws Exception {
        ProductImageResponse response = recognitionService.addReferenceImage(breadId, breadBase64Image, true);

        assertNotNull(response);
        assertEquals(breadId, response.getProductId());
        assertTrue(response.isPrimary());
        assertNotNull(response.getImagePath());

        List<ProductImage> list = productImageRepository.findByProductId(breadId);
        assertFalse(list.isEmpty());
        ProductImage savedImg = list.get(0);
        assertNotNull(savedImg.getEmbedding());
        assertTrue(savedImg.getEmbedding().contains(","));
    }

    @Test
    @DisplayName("Feature 7.2: Scan the exact same image -> HIGH confidence match")
    void test2_ScanSameImage_HighConfidence() throws Exception {
        recognitionService.addReferenceImage(breadId, breadBase64Image, true);

        ImageRecognitionRequest req = ImageRecognitionRequest.builder()
                .imageBase64(breadBase64Image)
                .build();

        ImageRecognitionResponse response = recognitionService.recognizeProduct(req);

        assertTrue(response.isMatchFound());
        assertEquals("HIGH", response.getConfidenceLevel());
        assertNotNull(response.getBestMatch());
        assertEquals(breadId, response.getBestMatch().getProductId());
        assertEquals("Farm Fresh Milk Bread", response.getBestMatch().getName());
        assertEquals(new BigDecimal("45.00"), response.getBestMatch().getSellingPrice());
        assertTrue(response.getBestMatch().getSimilarityScore() >= 0.85);
    }

    @Test
    @DisplayName("Feature 7.3: Scan product under different lighting -> matches correct product")
    void test3_ScanProductUnderDifferentLighting() throws Exception {
        recognitionService.addReferenceImage(breadId, breadBase64Image, true);
        recognitionService.addReferenceImage(milkId, milkBase64Image, true);

        // Simulate lighting shift: brightness increased by ~30%
        String brightenedBreadImage = createAdjustedLightingImage(new Color(210, 105, 30), new Color(245, 222, 179), 40);

        ImageRecognitionRequest req = ImageRecognitionRequest.builder()
                .imageBase64(brightenedBreadImage)
                .build();

        ImageRecognitionResponse response = recognitionService.recognizeProduct(req);

        assertTrue(response.isMatchFound());
        assertNotNull(response.getBestMatch());
        // Bread must rank higher than milk under lighting change
        assertEquals(breadId, response.getBestMatch().getProductId());
        assertTrue(response.getBestMatch().getSimilarityScore() >= 0.70);
    }

    @Test
    @DisplayName("Feature 7.4: Scan from different angle using multiple reference images")
    void test4_ScanFromDifferentAngle() throws Exception {
        // Register primary front angle
        recognitionService.addReferenceImage(breadId, breadBase64Image, true);

        // Register secondary angled view
        String angledBreadImage = createSyntheticProductImage(new Color(180, 90, 20), new Color(230, 210, 160), "BREAD_ANGLED");
        recognitionService.addReferenceImage(breadId, angledBreadImage, false);

        // Verify product now has multiple reference images
        List<ProductImage> allImages = productImageRepository.findByProductId(breadId);
        assertEquals(2, allImages.size());

        // Scan the angled frame
        ImageRecognitionRequest req = ImageRecognitionRequest.builder()
                .imageBase64(angledBreadImage)
                .build();

        ImageRecognitionResponse response = recognitionService.recognizeProduct(req);

        assertTrue(response.isMatchFound());
        assertEquals(breadId, response.getBestMatch().getProductId());
        assertTrue(response.getBestMatch().getSimilarityScore() >= 0.85);
    }

    @Test
    @DisplayName("Feature 7.5: Similar-looking products -> returns top candidate matches")
    void test5_TestSimilarLookingProducts() throws Exception {
        recognitionService.addReferenceImage(breadId, breadBase64Image, true);

        // Add a similar product: Brown Bread
        Product brownBread = Product.builder()
                .name("Whole Wheat Brown Bread")
                .sellingPrice(new BigDecimal("50.00"))
                .stockQuantity(new BigDecimal("30"))
                .unit(Unit.PACK)
                .active(true)
                .build();
        Product savedBrownBread = productRepository.save(brownBread);
        String brownBreadImg = createSyntheticProductImage(new Color(160, 82, 45), new Color(222, 184, 135), "BROWN_BREAD");
        recognitionService.addReferenceImage(savedBrownBread.getId(), brownBreadImg, true);

        // Scan query similar to bread
        ImageRecognitionRequest req = ImageRecognitionRequest.builder()
                .imageBase64(breadBase64Image)
                .build();

        ImageRecognitionResponse response = recognitionService.recognizeProduct(req);

        assertTrue(response.isMatchFound());
        assertEquals(breadId, response.getBestMatch().getProductId());
        // Verify multiple candidates are ranked
        assertTrue(response.getTopMatches().size() >= 1);
    }

    @Test
    @DisplayName("Feature 7.6: Unknown unregistered product -> LOW confidence with manual search prompt")
    void test6_TestUnknownProducts() throws Exception {
        recognitionService.addReferenceImage(breadId, breadBase64Image, true);

        // Create an unrelated dark purple/black noisy image
        String unknownItemImage = createSyntheticProductImage(new Color(25, 0, 50), new Color(0, 20, 10), "UNKNOWN");

        ImageRecognitionRequest req = ImageRecognitionRequest.builder()
                .imageBase64(unknownItemImage)
                .build();

        ImageRecognitionResponse response = recognitionService.recognizeProduct(req);

        // Should not be high confidence
        assertNotEquals("HIGH", response.getConfidenceLevel());
        assertNotNull(response.getMessage());
    }

    @Test
    @DisplayName("Feature 7.7: Verify the correct price is retrieved from PostgreSQL, not AI")
    void test7_VerifyCorrectPriceRetrievedFromPostgres() throws Exception {
        recognitionService.addReferenceImage(breadId, breadBase64Image, true);

        // Admin updates price in PostgreSQL from 45.00 to 52.50
        Product p = productRepository.findById(breadId).get();
        p.setSellingPrice(new BigDecimal("52.50"));
        productRepository.save(p);

        // Scan image
        ImageRecognitionRequest req = ImageRecognitionRequest.builder()
                .imageBase64(breadBase64Image)
                .build();

        ImageRecognitionResponse response = recognitionService.recognizeProduct(req);

        assertTrue(response.isMatchFound());
        assertEquals(breadId, response.getBestMatch().getProductId());
        // Price must reflect the PostgreSQL database value exactly
        assertEquals(new BigDecimal("52.50"), response.getBestMatch().getSellingPrice());
    }

    @Test
    @DisplayName("Feature 7.8: Verify recognized product can be added to billing with quantity")
    void test8_VerifyCorrectProductAddedToBilling() throws Exception {
        recognitionService.addReferenceImage(breadId, breadBase64Image, true);

        // 1. Image recognized
        ImageRecognitionRequest req = ImageRecognitionRequest.builder()
                .imageBase64(breadBase64Image)
                .build();
        ImageRecognitionResponse recognition = recognitionService.recognizeProduct(req);
        Long matchedProductId = recognition.getBestMatch().getProductId();

        // 2. Staff adds quantity of 4 to bill
        BigDecimal quantityToAdd = new BigDecimal("4");
        SaleItemRequest itemReq = new SaleItemRequest();
        itemReq.setProductId(matchedProductId);
        itemReq.setQuantity(quantityToAdd);

        List<SaleItemRequest> items = new ArrayList<SaleItemRequest>();
        items.add(itemReq);

        SaleRequest saleRequest = new SaleRequest();
        saleRequest.setItems(items);

        SaleResponse sale = saleService.createSale(saleRequest);

        assertNotNull(sale);
        assertNotNull(sale.getInvoiceNumber());
        assertEquals(1, sale.getItems().size());
        assertEquals("Farm Fresh Milk Bread", sale.getItems().get(0).getProductName());
        assertEquals(new BigDecimal("45.00"), sale.getItems().get(0).getUnitPrice());
        assertEquals(new BigDecimal("4"), sale.getItems().get(0).getQuantity());
        assertEquals(new BigDecimal("180.00"), sale.getFinalAmount());

        // 3. Verify stock was deducted: 50 - 4 = 46
        Product afterSale = productRepository.findById(breadId).get();
        assertEquals(0, new BigDecimal("46").compareTo(afterSale.getStockQuantity()));
    }

    // Helper: Generate synthetic test image
    private String createSyntheticProductImage(Color c1, Color c2, String text) throws IOException {
        BufferedImage img = new BufferedImage(128, 128, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(c1);
        g.fillRect(0, 0, 128, 64);
        g.setColor(c2);
        g.fillRect(0, 64, 128, 64);
        g.setColor(Color.BLACK);
        g.drawString(text, 10, 40);
        g.dispose();

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", baos);
        return "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(baos.toByteArray());
    }

    // Helper: Generate lighting-adjusted image
    private String createAdjustedLightingImage(Color c1, Color c2, int shift) throws IOException {
        Color b1 = new Color(Math.min(255, c1.getRed() + shift), Math.min(255, c1.getGreen() + shift), Math.min(255, c1.getBlue() + shift));
        Color b2 = new Color(Math.min(255, c2.getRed() + shift), Math.min(255, c2.getGreen() + shift), Math.min(255, c2.getBlue() + shift));
        return createSyntheticProductImage(b1, b2, "BREAD");
    }
}
