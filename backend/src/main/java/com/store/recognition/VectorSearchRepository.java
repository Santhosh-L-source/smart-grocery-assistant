package com.store.recognition;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

@Repository
public class VectorSearchRepository {

    public static final int VECTOR_DIMENSIONS = 512;

    private final JdbcTemplate jdbcTemplate;
    private volatile Boolean postgresDatabase;

    public VectorSearchRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public static class EmbeddingMatchRow {
        private final Long productId;
        private final double similarity;

        public EmbeddingMatchRow(Long productId, double similarity) {
            this.productId = productId;
            this.similarity = similarity;
        }

        public Long getProductId() {
            return productId;
        }

        public double getSimilarity() {
            return similarity;
        }
    }

    public static class EmbeddingMatchRowMapper implements RowMapper<EmbeddingMatchRow> {
        @Override
        public EmbeddingMatchRow mapRow(ResultSet rs, int rowNum) throws SQLException {
            return new EmbeddingMatchRow(
                    rs.getLong("product_id"),
                    rs.getDouble("similarity")
            );
        }
    }

    public static class CalibrationEmbeddingRow {
        private final Long id;
        private final Long productId;
        private final Long imageId;
        private final String variant;
        private final float[] vector;

        public CalibrationEmbeddingRow(Long id, Long productId, Long imageId, String variant, float[] vector) {
            this.id = id;
            this.productId = productId;
            this.imageId = imageId;
            this.variant = variant;
            this.vector = vector;
        }

        public Long getId() {
            return id;
        }

        public Long getProductId() {
            return productId;
        }

        public Long getImageId() {
            return imageId;
        }

        public String getVariant() {
            return variant;
        }

        public float[] getVector() {
            return vector;
        }
    }

    public static class CalibrationEmbeddingRowMapper implements RowMapper<CalibrationEmbeddingRow> {
        @Override
        public CalibrationEmbeddingRow mapRow(ResultSet rs, int rowNum) throws SQLException {
            String rawVec = rs.getString("embedding_text");
            return new CalibrationEmbeddingRow(
                    rs.getLong("id"),
                    rs.getLong("product_id"),
                    rs.getLong("image_id"),
                    rs.getString("variant"),
                    parsePgVectorString(rawVec)
            );
        }
    }

    private boolean isPostgreSQL() {
        if (postgresDatabase != null) {
            return postgresDatabase;
        }
        DataSource ds = jdbcTemplate.getDataSource();
        if (ds == null) {
            postgresDatabase = false;
            return false;
        }
        try (Connection conn = ds.getConnection()) {
            String product = conn.getMetaData().getDatabaseProductName();
            postgresDatabase = product != null && product.toLowerCase().contains("postgresql");
        } catch (SQLException e) {
            postgresDatabase = false;
        }
        return postgresDatabase;
    }

    public void saveEmbedding(Long productId, Long imageId, String variant, String model, float[] vector) {
        String vectorLiteral = toPgVectorString(vector);
        if (isPostgreSQL()) {
            String sql = "INSERT INTO product_image_embeddings (product_id, image_id, variant, model, embedding) " +
                    "VALUES (?, ?, ?, ?, ?::vector)";
            jdbcTemplate.update(sql, productId, imageId, variant, model, vectorLiteral);
        } else {
            ensureH2TableExists();
            String sql = "INSERT INTO product_image_embeddings (product_id, image_id, variant, model, embedding) " +
                    "VALUES (?, ?, ?, ?, ?)";
            jdbcTemplate.update(sql, productId, imageId, variant, model, vectorLiteral);
        }
    }

    public List<EmbeddingMatchRow> findTopMatchesForFrame(float[] frameVector, String model, int limit) {
        String vectorLiteral = toPgVectorString(frameVector);
        if (isPostgreSQL()) {
            String sql = "SELECT e.product_id, (1.0 - (e.embedding <=> ?::vector)) AS similarity " +
                    "FROM product_image_embeddings e " +
                    "JOIN product_images pi ON pi.id = e.image_id " +
                    "JOIN products p ON p.id = e.product_id " +
                    "WHERE pi.approved = true AND p.active = true AND e.model = ? " +
                    "ORDER BY e.embedding <=> ?::vector " +
                    "LIMIT ?";
            return jdbcTemplate.query(sql, new EmbeddingMatchRowMapper(), vectorLiteral, model, vectorLiteral, limit);
        } else {
            ensureH2TableExists();
            String sql = "SELECT e.id, e.product_id, e.image_id, e.variant, e.embedding AS embedding_text " +
                    "FROM product_image_embeddings e " +
                    "JOIN product_images pi ON pi.id = e.image_id " +
                    "JOIN products p ON p.id = e.product_id " +
                    "WHERE pi.approved = true AND p.active = true AND e.model = ?";
            List<CalibrationEmbeddingRow> rows = jdbcTemplate.query(sql, new CalibrationEmbeddingRowMapper(), model);
            List<EmbeddingMatchRow> scored = new ArrayList<EmbeddingMatchRow>();
            for (CalibrationEmbeddingRow row : rows) {
                double sim = cosineSimilarity(frameVector, row.getVector());
                scored.add(new EmbeddingMatchRow(row.getProductId(), sim));
            }
            for (int i = 0; i < scored.size() - 1; i++) {
                for (int j = i + 1; j < scored.size(); j++) {
                    if (scored.get(j).getSimilarity() > scored.get(i).getSimilarity()) {
                        EmbeddingMatchRow tmp = scored.get(i);
                        scored.set(i, scored.get(j));
                        scored.set(j, tmp);
                    }
                }
            }
            List<EmbeddingMatchRow> top = new ArrayList<EmbeddingMatchRow>();
            for (int i = 0; i < Math.min(limit, scored.size()); i++) {
                top.add(scored.get(i));
            }
            return top;
        }
    }

    public List<CalibrationEmbeddingRow> findAllApprovedEmbeddings(String model) {
        if (isPostgreSQL()) {
            String sql = "SELECT e.id, e.product_id, e.image_id, e.variant, e.embedding::text AS embedding_text " +
                    "FROM product_image_embeddings e " +
                    "JOIN product_images pi ON pi.id = e.image_id " +
                    "JOIN products p ON p.id = e.product_id " +
                    "WHERE pi.approved = true AND p.active = true AND e.model = ?";
            return jdbcTemplate.query(sql, new CalibrationEmbeddingRowMapper(), model);
        } else {
            ensureH2TableExists();
            String sql = "SELECT e.id, e.product_id, e.image_id, e.variant, e.embedding AS embedding_text " +
                    "FROM product_image_embeddings e " +
                    "JOIN product_images pi ON pi.id = e.image_id " +
                    "JOIN products p ON p.id = e.product_id " +
                    "WHERE pi.approved = true AND p.active = true AND e.model = ?";
            return jdbcTemplate.query(sql, new CalibrationEmbeddingRowMapper(), model);
        }
    }

    public void deleteByImageId(Long imageId) {
        if (!isPostgreSQL()) {
            ensureH2TableExists();
        }
        jdbcTemplate.update("DELETE FROM product_image_embeddings WHERE image_id = ?", imageId);
    }

    private void ensureH2TableExists() {
        jdbcTemplate.execute(
                "CREATE TABLE IF NOT EXISTS product_image_embeddings (" +
                        "id BIGINT AUTO_INCREMENT PRIMARY KEY, " +
                        "product_id BIGINT NOT NULL, " +
                        "image_id BIGINT NOT NULL, " +
                        "variant VARCHAR(20) NOT NULL, " +
                        "model VARCHAR(255) NOT NULL, " +
                        "embedding CLOB NOT NULL, " +
                        "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)"
        );
    }

    public static String toPgVectorString(float[] vector) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) {
                sb.append(",");
            }
            sb.append(vector[i]);
        }
        sb.append("]");
        return sb.toString();
    }

    public static float[] parsePgVectorString(String text) {
        if (text == null) {
            return new float[0];
        }
        String cleaned = text.trim();
        if (cleaned.startsWith("[")) {
            cleaned = cleaned.substring(1);
        }
        if (cleaned.endsWith("]")) {
            cleaned = cleaned.substring(0, cleaned.length() - 1);
        }
        if (cleaned.isEmpty()) {
            return new float[0];
        }
        String[] parts = cleaned.split(",");
        float[] vec = new float[parts.length];
        for (int i = 0; i < parts.length; i++) {
            vec[i] = Float.parseFloat(parts[i].trim());
        }
        return vec;
    }

    public static double cosineSimilarity(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length || a.length == 0) {
            return 0.0;
        }
        double dot = 0.0;
        double normA = 0.0;
        double normB = 0.0;
        for (int i = 0; i < a.length; i++) {
            dot += (double) a[i] * b[i];
            normA += (double) a[i] * a[i];
            normB += (double) b[i] * b[i];
        }
        if (normA == 0.0 || normB == 0.0) {
            return 0.0;
        }
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }
}
