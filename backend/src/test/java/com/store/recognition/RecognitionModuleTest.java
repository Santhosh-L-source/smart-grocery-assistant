package com.store.recognition;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.store.dto.ProductImageResponse;
import com.store.dto.ProductResponse;
import com.store.entity.Product;
import com.store.enums.Unit;
import com.store.recognition.dto.*;
import com.store.repository.ProductImageRepository;
import com.store.repository.ProductRepository;
import com.store.service.ProductService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class RecognitionModuleTest {

    private static final String MODEL = "Xenova/clip-vit-base-patch32";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private ProductImageRepository productImageRepository;

    @Autowired
    private ProductService productService;

    @Autowired
    private RecognitionModuleService recognitionModuleService;

    private Long milkId;
    private Long teaId;
    private byte[] jpegBytes;

    @BeforeEach
    void setUp() throws IOException {
        Product milk = productRepository.save(Product.builder()
                .name("Aavin Green Milk")
                .brand("Aavin")
                .sellingPrice(new BigDecimal("30.00"))
                .stockQuantity(new BigDecimal("25"))
                .unit(Unit.LITER)
                .active(true)
                .build());
        milkId = milk.getId();

        Product tea = productRepository.save(Product.builder()
                .name("3 Roses Dust Tea")
                .brand("Brooke Bond")
                .sellingPrice(new BigDecimal("110.00"))
                .stockQuantity(new BigDecimal("15"))
                .unit(Unit.PACK)
                .active(true)
                .build());
        teaId = tea.getId();

        BufferedImage img = new BufferedImage(500, 400, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.GREEN);
        g.fillRect(0, 0, 500, 400);
        g.dispose();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", baos);
        jpegBytes = baos.toByteArray();
    }

    private List<Float> unitVector(int hotIndex) {
        List<Float> vec = new ArrayList<Float>(512);
        for (int i = 0; i < 512; i++) {
            vec.add(i == hotIndex ? 1.0f : 0.0f);
        }
        return vec;
    }

    private List<VariantEmbeddingDto> singleVariant(String variant, int hotIndex) {
        List<VariantEmbeddingDto> list = new ArrayList<VariantEmbeddingDto>();
        list.add(VariantEmbeddingDto.builder()
                .variant(variant)
                .vector(unitVector(hotIndex))
                .build());
        return list;
    }

    @Test
    @WithMockUser(username = "Admin@5780", roles = {"ADMIN"})
    void enrollMultipart_GeneratesThumbnail_UpdatesProductMetadata_AndServesWithETag() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "milk.jpg", "image/jpeg", jpegBytes);
        String embJson = objectMapper.writeValueAsString(singleVariant("original", 0));

        mockMvc.perform(multipart("/api/products/" + milkId + "/images")
                        .file(file)
                        .param("embeddings", embJson)
                        .param("model", MODEL)
                        .param("isPrimary", "true"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.approved").value(true))
                .andExpect(jsonPath("$.data.source").value("ENROLLED"));

        ProductResponse prod = productService.getProduct(milkId);
        assertNotNull(prod.getPrimaryImageId());
        assertEquals(1, prod.getImageCount());

        String etag = mockMvc.perform(get("/api/images/" + prod.getPrimaryImageId() + "?size=thumb"))
                .andExpect(status().isOk())
                .andExpect(header().exists("ETag"))
                .andExpect(header().string("Cache-Control", "max-age=86400, private"))
                .andExpect(content().contentType("image/jpeg"))
                .andReturn()
                .getResponse()
                .getHeader("ETag");

        mockMvc.perform(get("/api/images/" + prod.getPrimaryImageId() + "?size=thumb")
                        .header("If-None-Match", etag))
                .andExpect(status().isNotModified());
    }

    @Test
    @WithMockUser(username = "Admin@5780", roles = {"ADMIN"})
    void enrollInvalidContent_DisguisedAsJpg_Returns400() throws Exception {
        MockMultipartFile fake = new MockMultipartFile(
                "file", "fake.jpg", "image/jpeg", "NOT_AN_IMAGE_PAYLOAD_1234567890".getBytes());
        String embJson = objectMapper.writeValueAsString(singleVariant("original", 0));

        mockMvc.perform(multipart("/api/products/" + milkId + "/images")
                        .file(fake)
                        .param("embeddings", embJson)
                        .param("model", MODEL))
                .andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser(username = "5780", roles = {"STAFF"})
    void matchFrames_ValidatesLengthModel_AppliesOcrBoost_AndReturnsDbPrice() throws Exception {
        // Enroll milk at index 0 and tea at index 10
        MockMultipartFile file = new MockMultipartFile("file", "milk.jpg", "image/jpeg", jpegBytes);
        recognitionModuleService.enrollMultipartImage(milkId, file, singleVariant("original", 0), MODEL, true);

        // Wrong vector length -> 400
        List<List<Float>> badFrames = new ArrayList<List<Float>>();
        badFrames.add(List.of(0.1f, 0.2f));
        mockMvc.perform(post("/api/recognition/match")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                RecognitionMatchRequest.builder().model(MODEL).frames(badFrames).build())))
                .andExpect(status().isBadRequest());

        // Model mismatch -> 400
        List<List<Float>> goodFrames = new ArrayList<List<Float>>();
        goodFrames.add(unitVector(0));
        mockMvc.perform(post("/api/recognition/match")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                RecognitionMatchRequest.builder().model("wrong/model").frames(goodFrames).build())))
                .andExpect(status().isBadRequest());

        // Valid match -> HIGH tier with current DB price 30.00
        mockMvc.perform(post("/api/recognition/match")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                RecognitionMatchRequest.builder()
                                        .model(MODEL)
                                        .frames(goodFrames)
                                        .ocrText("Aavin Green Milk 500ml")
                                        .build())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tier").value("HIGH"))
                .andExpect(jsonPath("$.data.matches[0].id").value(milkId))
                .andExpect(jsonPath("$.data.matches[0].price").value(30.00));
    }

    @Test
    @WithMockUser(username = "5780", roles = {"STAFF"})
    void correctionsWorkflow_UnapprovedExcluded_UntilAdminApproves() throws Exception {
        String base64 = Base64.getEncoder().encodeToString(jpegBytes);
        CorrectionRequest corrReq = CorrectionRequest.builder()
                .productId(teaId)
                .image("data:image/jpeg;base64," + base64)
                .model(MODEL)
                .embeddings(singleVariant("original", 55))
                .build();

        ProductImageResponse saved = recognitionModuleService.submitCorrection(corrReq);
        assertFalse(saved.isApproved());
        assertEquals("CORRECTION", saved.getSource());

        // Before approval: vector 55 must NOT match
        List<List<Float>> queryFrames = new ArrayList<List<Float>>();
        queryFrames.add(unitVector(55));
        RecognitionMatchResponse beforeApprove = recognitionModuleService.matchFrames(
                RecognitionMatchRequest.builder().model(MODEL).frames(queryFrames).build());
        assertEquals("NONE", beforeApprove.getTier());

        // After approval: vector 55 matches teaId
        recognitionModuleService.approveCorrection(saved.getId());
        RecognitionMatchResponse afterApprove = recognitionModuleService.matchFrames(
                RecognitionMatchRequest.builder().model(MODEL).frames(queryFrames).build());
        assertEquals("HIGH", afterApprove.getTier());
        assertEquals(teaId, afterApprove.getMatches().get(0).getId());
    }

    @Test
    @WithMockUser(username = "5780", roles = {"STAFF"})
    void variantConflict_SameBrandSimilarEmbedding_DifferentPrice_ForcesPickerWithOcrDisambiguation() throws Exception {
        // Enroll two variants of the same brand at nearly identical embedding positions
        Product bru3 = productRepository.save(Product.builder()
                .name("Bru Instant Coffee 3g")
                .brand("Bru")
                .sellingPrice(new java.math.BigDecimal("3.00"))
                .stockQuantity(new java.math.BigDecimal("200"))
                .unit(com.store.enums.Unit.PACK)
                .active(true)
                .build());
        Product bru5 = productRepository.save(Product.builder()
                .name("Bru Instant Coffee 5g")
                .brand("Bru")
                .sellingPrice(new java.math.BigDecimal("5.00"))
                .stockQuantity(new java.math.BigDecimal("150"))
                .unit(com.store.enums.Unit.PACK)
                .active(true)
                .build());

        // Use adjacent hot indices so cosine similarity between them is 0 but each matches itself at 1.0
        MockMultipartFile file3 = new MockMultipartFile("file", "bru3.jpg", "image/jpeg", jpegBytes);
        recognitionModuleService.enrollMultipartImage(bru3.getId(), file3, singleVariant("original", 100), MODEL, true);

        MockMultipartFile file5 = new MockMultipartFile("file", "bru5.jpg", "image/jpeg", jpegBytes);
        recognitionModuleService.enrollMultipartImage(bru5.getId(), file5, singleVariant("original", 101), MODEL, true);

        // Create a query vector that is equidistant to both (average of index 100 and 101)
        List<Float> mixedVec = new ArrayList<Float>(512);
        for (int i = 0; i < 512; i++) {
            mixedVec.add((i == 100 || i == 101) ? 0.707f : 0.0f);
        }
        List<List<Float>> frames = new ArrayList<List<Float>>();
        frames.add(mixedVec);

        // Without OCR: should detect variant conflict and force MEDIUM tier
        RecognitionMatchResponse noOcr = recognitionModuleService.matchFrames(
                RecognitionMatchRequest.builder().model(MODEL).frames(frames).build());
        assertTrue(noOcr.isVariantConflict(), "Should detect variant conflict for same-brand different-price products");
        assertEquals("MEDIUM", noOcr.getTier(), "Variant conflict should force MEDIUM tier");
        assertTrue(noOcr.getMatches().size() >= 2, "Should return both variants");

        // With OCR containing ₹5: should boost Bru 5g above Bru 3g
        RecognitionMatchResponse withOcr = recognitionModuleService.matchFrames(
                RecognitionMatchRequest.builder()
                        .model(MODEL)
                        .frames(frames)
                        .ocrText("Bru Instant Coffee ₹5")
                        .build());
        assertTrue(withOcr.isVariantConflict());
        assertEquals(bru5.getId(), withOcr.getMatches().get(0).getId(),
                "OCR price ₹5 should rank Bru 5g above Bru 3g");

        // With OCR containing ₹3: should boost Bru 3g above Bru 5g
        RecognitionMatchResponse withOcr3 = recognitionModuleService.matchFrames(
                RecognitionMatchRequest.builder()
                        .model(MODEL)
                        .frames(frames)
                        .ocrText("Bru Instant Coffee ₹3")
                        .build());
        assertTrue(withOcr3.isVariantConflict());
        assertEquals(bru3.getId(), withOcr3.getMatches().get(0).getId(),
                "OCR price ₹3 should rank Bru 3g above Bru 5g");
    }
}
