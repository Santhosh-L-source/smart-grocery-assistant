package com.store.service;

import com.store.dto.VoiceBillingResponse;
import com.store.dto.VoiceConfirmRequest;
import com.store.dto.VoiceParseRequest;
import com.store.dto.VoiceParseResponse;
import com.store.dto.VoiceProductParseResponse;
import com.store.entity.Product;
import com.store.enums.Unit;
import com.store.exception.ResourceNotFoundException;
import com.store.repository.PriceHistoryRepository;
import com.store.repository.ProductRepository;
import com.store.repository.SaleRepository;
import com.store.repository.StockMovementRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = "app.groq.api-key=")
@Transactional
class VoiceServiceTest {

    @Autowired
    private VoiceService voiceService;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private PriceHistoryRepository priceHistoryRepository;

    @Autowired
    private StockMovementRepository stockMovementRepository;

    @Autowired
    private SaleRepository saleRepository;

    private Product egg;
    private Product rice;
    private Product greenMilk;
    private Product blueMilk;
    private Product tomato;

    @BeforeEach
    void setUp() {
        org.springframework.test.util.ReflectionTestUtils.setField(voiceService, "groqApiKey", "");
        priceHistoryRepository.deleteAll();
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

        rice = productRepository.save(Product.builder()
                .name("Rice")
                .sellingPrice(new BigDecimal("60.00"))
                .stockQuantity(new BigDecimal("50"))
                .unit(Unit.KG)
                .active(true)
                .build());

        greenMilk = productRepository.save(Product.builder()
                .name("Green Milk")
                .sellingPrice(new BigDecimal("25.00"))
                .stockQuantity(new BigDecimal("40"))
                .unit(Unit.PACK)
                .active(true)
                .build());

        blueMilk = productRepository.save(Product.builder()
                .name("Blue Milk")
                .sellingPrice(new BigDecimal("20.00"))
                .stockQuantity(new BigDecimal("40"))
                .unit(Unit.PACK)
                .active(true)
                .build());

        tomato = productRepository.save(Product.builder()
                .name("Tomato")
                .sellingPrice(new BigDecimal("35.00"))
                .stockQuantity(new BigDecimal("30"))
                .unit(Unit.KG)
                .active(true)
                .build());
    }

    @Test
    void testPhase2Command1_EggRateEightRupeesToday() {
        VoiceParseRequest request = new VoiceParseRequest();
        request.setTranscript("Egg rate is 8 rupees today.");

        VoiceParseResponse response = voiceService.parseVoiceCommand(request);

        assertFalse(response.isAmbiguous(), "Egg should match uniquely");
        assertEquals(egg.getId(), response.getProductId());
        assertEquals(0, new BigDecimal("8").compareTo(response.getNewPrice()));
        assertEquals(0, new BigDecimal("6.00").compareTo(response.getCurrentPrice()));
        assertTrue(response.getMessage().contains("Egg"));

        // Crucial: Voice parse MUST NOT modify database
        Product inDb = productRepository.findById(egg.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("6.00").compareTo(inDb.getSellingPrice()));
    }

    @Test
    void testPhase2Command2_UpdateRicePriceTo65PerKg() {
        VoiceParseRequest request = new VoiceParseRequest();
        request.setTranscript("Update rice price to 65 rupees per kg.");

        VoiceParseResponse response = voiceService.parseVoiceCommand(request);

        assertFalse(response.isAmbiguous());
        assertEquals(rice.getId(), response.getProductId());
        assertEquals(0, new BigDecimal("65").compareTo(response.getNewPrice()));
        assertEquals("kg", response.getUnit());

        Product inDb = productRepository.findById(rice.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("60.00").compareTo(inDb.getSellingPrice()));
    }

    @Test
    void testPhase2Command3_GreenMilkPriceIncreasedTo30() {
        VoiceParseRequest request = new VoiceParseRequest();
        request.setTranscript("Green milk price increased to 30.");

        VoiceParseResponse response = voiceService.parseVoiceCommand(request);

        assertFalse(response.isAmbiguous());
        assertEquals(greenMilk.getId(), response.getProductId());
        assertEquals(0, new BigDecimal("30").compareTo(response.getNewPrice()));

        Product inDb = productRepository.findById(greenMilk.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("25.00").compareTo(inDb.getSellingPrice()));
    }

    @Test
    void testPhase2Command4_ChangeTomatoPriceTo40Rupees() {
        VoiceParseRequest request = new VoiceParseRequest();
        request.setTranscript("Change tomato price to 40 rupees.");

        VoiceParseResponse response = voiceService.parseVoiceCommand(request);

        assertFalse(response.isAmbiguous());
        assertEquals(tomato.getId(), response.getProductId());
        assertEquals(0, new BigDecimal("40").compareTo(response.getNewPrice()));

        Product inDb = productRepository.findById(tomato.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("35.00").compareTo(inDb.getSellingPrice()));
    }

    @Test
    void testPhase2Command5_BlueMilkPriceDecreasedTo22() {
        VoiceParseRequest request = new VoiceParseRequest();
        request.setTranscript("Blue milk price decreased to 22.");

        VoiceParseResponse response = voiceService.parseVoiceCommand(request);

        assertFalse(response.isAmbiguous());
        assertEquals(blueMilk.getId(), response.getProductId());
        assertEquals(0, new BigDecimal("22").compareTo(response.getNewPrice()));

        Product inDb = productRepository.findById(blueMilk.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("20.00").compareTo(inDb.getSellingPrice()));
    }

    @Test
    void testHandlingUnknownProduct() {
        VoiceParseRequest request = new VoiceParseRequest();
        request.setTranscript("Change dragonfruit price to 150 rupees.");

        VoiceParseResponse response = voiceService.parseVoiceCommand(request);

        assertTrue(response.isAmbiguous());
        assertNotNull(response.getMessage());
        assertTrue(response.getMessage().contains("No product found"));
    }

    @Test
    void testHandlingAmbiguousProductNames() {
        VoiceParseRequest request = new VoiceParseRequest();
        request.setTranscript("Milk price is 28 rupees.");

        VoiceParseResponse response = voiceService.parseVoiceCommand(request);

        assertTrue(response.isAmbiguous(), "Multiple milk products exist, should be ambiguous");
        assertNotNull(response.getMatches());
        assertTrue(response.getMatches().size() >= 2);
    }

    @Test
    void testRejectInvalidOrNegativePrice() {
        VoiceParseRequest request = new VoiceParseRequest();
        request.setTranscript("Egg rate is 0 rupees today.");

        VoiceParseResponse response = voiceService.parseVoiceCommand(request);

        assertTrue(response.isAmbiguous());
        assertTrue(response.getMessage().toLowerCase().contains("greater than zero")
                || response.getMessage().toLowerCase().contains("could not understand"));
    }

    @Test
    void confirmPriceUpdateSuccessfully() {
        VoiceConfirmRequest request = new VoiceConfirmRequest();
        request.setProductId(egg.getId());
        request.setNewPrice(new BigDecimal("7.00"));

        var result = voiceService.confirmPriceUpdate(request, "admin");

        assertEquals(0, new BigDecimal("7.00").compareTo(result.getSellingPrice()));

        Product updated = productRepository.findById(egg.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("7.00").compareTo(updated.getSellingPrice()));
    }

    @Test
    void confirmPriceUpdateRecordsPriceHistory() {
        VoiceConfirmRequest request = new VoiceConfirmRequest();
        request.setProductId(egg.getId());
        request.setNewPrice(new BigDecimal("7.00"));

        voiceService.confirmPriceUpdate(request, "admin");

        var history = priceHistoryRepository.findByProductIdOrderByUpdatedAtDesc(
                egg.getId(), org.springframework.data.domain.PageRequest.of(0, 10));

        assertEquals(1, history.getTotalElements());
        var entry = history.getContent().get(0);
        assertEquals(0, new BigDecimal("6.00").compareTo(entry.getOldPrice()));
        assertEquals(0, new BigDecimal("7.00").compareTo(entry.getNewPrice()));
        assertEquals(com.store.enums.UpdateSource.VOICE, entry.getUpdateSource());
    }

    @Test
    void rejectConfirmForNonExistentProduct() {
        VoiceConfirmRequest request = new VoiceConfirmRequest();
        request.setProductId(99999L);
        request.setNewPrice(new BigDecimal("10.00"));

        assertThrows(ResourceNotFoundException.class,
                () -> voiceService.confirmPriceUpdate(request, "admin"));
    }

    @Test
    void voiceUpdateRequiresExplicitConfirmation() {
        VoiceParseRequest parseRequest = new VoiceParseRequest();
        parseRequest.setTranscript("Egg rate is 7 rupees");
        voiceService.parseVoiceCommand(parseRequest);

        Product unchanged = productRepository.findById(egg.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("6.00").compareTo(unchanged.getSellingPrice()));
    }

    @Test
    void testTamilCommand_MuttaiRate8Rupees_TamilScript() {
        VoiceParseRequest request = new VoiceParseRequest();
        request.setTranscript("முட்டை விலை 8 ரூபாய்");

        VoiceParseResponse response = voiceService.parseVoiceCommand(request);

        assertFalse(response.isAmbiguous(), "முட்டை should map to Egg");
        assertEquals(egg.getId(), response.getProductId());
        assertEquals(0, new BigDecimal("8").compareTo(response.getNewPrice()));
    }

    @Test
    void testTamilCommand_ArisiKilo65_TamilScript() {
        VoiceParseRequest request = new VoiceParseRequest();
        request.setTranscript("அரிசி விலை கிலோ 65 ரூபாய்");

        VoiceParseResponse response = voiceService.parseVoiceCommand(request);

        assertFalse(response.isAmbiguous(), "அரிசி should map to Rice");
        assertEquals(rice.getId(), response.getProductId());
        assertEquals(0, new BigDecimal("65").compareTo(response.getNewPrice()));
        assertEquals("kg", response.getUnit());
    }

    @Test
    void testTamilCommand_Thakkali40_Tanglish() {
        VoiceParseRequest request = new VoiceParseRequest();
        request.setTranscript("thakkali vilai 40 roobai");

        VoiceParseResponse response = voiceService.parseVoiceCommand(request);

        assertFalse(response.isAmbiguous(), "thakkali should map to Tomato");
        assertEquals(tomato.getId(), response.getProductId());
        assertEquals(0, new BigDecimal("40").compareTo(response.getNewPrice()));
    }

    @Test
    void testTamilCommand_PachaiPaal30_TamilScript() {
        VoiceParseRequest request = new VoiceParseRequest();
        request.setTranscript("பச்சை பால் விலை 30");

        VoiceParseResponse response = voiceService.parseVoiceCommand(request);

        assertFalse(response.isAmbiguous(), "பச்சை பால் should map to Green Milk");
        assertEquals(greenMilk.getId(), response.getProductId());
        assertEquals(0, new BigDecimal("30").compareTo(response.getNewPrice()));
    }

    @Test
    void testVoiceBillingCommand_Add2Eggs() {
        VoiceParseRequest request = new VoiceParseRequest();
        request.setTranscript("Add 2 eggs");

        VoiceBillingResponse response = voiceService.parseVoiceBillingCommand(request);

        assertFalse(response.isAmbiguous());
        assertEquals(egg.getId(), response.getProductId());
        assertEquals("Egg", response.getProductName());
        assertEquals(0, new BigDecimal("2").compareTo(response.getQuantity()));
    }

    @Test
    void testVoiceBillingCommand_TamilMuttai5() {
        VoiceParseRequest request = new VoiceParseRequest();
        request.setTranscript("முட்டை 5");

        VoiceBillingResponse response = voiceService.parseVoiceBillingCommand(request);

        assertFalse(response.isAmbiguous());
        assertEquals(egg.getId(), response.getProductId());
        assertEquals("Egg", response.getProductName());
        assertEquals(0, new BigDecimal("5").compareTo(response.getQuantity()));
    }

    @Test
    void testVoiceProductCommand_EnglishNewProduct_BritanniaBread() {
        VoiceParseRequest request = new VoiceParseRequest();
        request.setTranscript("Add Britannia Milk Bread price 45 pack");

        VoiceProductParseResponse response = voiceService.parseVoiceNewProductCommand(request);

        assertTrue(response.isSuccess());
        assertNotNull(response.getName());
        assertTrue(response.getName().toLowerCase().contains("bread"));
        assertEquals(0, new BigDecimal("45").compareTo(response.getSellingPrice()));
        assertEquals("PACK", response.getUnit());
    }

    @Test
    void testVoiceProductCommand_TamilNewProduct_Atta() {
        VoiceParseRequest request = new VoiceParseRequest();
        request.setTranscript("ஆசீர்வாத் கோதுமை மாவு விலை 65 கிலோ");

        VoiceProductParseResponse response = voiceService.parseVoiceNewProductCommand(request);

        assertTrue(response.isSuccess());
        assertNotNull(response.getName());
        assertEquals(0, new BigDecimal("65").compareTo(response.getSellingPrice()));
        assertEquals("KG", response.getUnit());
    }
}
