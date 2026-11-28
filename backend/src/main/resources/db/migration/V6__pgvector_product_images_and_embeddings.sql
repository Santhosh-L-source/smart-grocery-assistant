-- V6: Enable pgvector, upgrade product_images for BYTEA storage + corrections,
-- and create product_image_embeddings with 512-dim vector & HNSW cosine index.

CREATE EXTENSION IF NOT EXISTS vector;

-- Upgrade product_images table while preserving existing rows
ALTER TABLE product_images ADD COLUMN IF NOT EXISTS content_type VARCHAR(100);
ALTER TABLE product_images ADD COLUMN IF NOT EXISTS image BYTEA;
ALTER TABLE product_images ADD COLUMN IF NOT EXISTS thumbnail BYTEA;
ALTER TABLE product_images ADD COLUMN IF NOT EXISTS source VARCHAR(20) NOT NULL DEFAULT 'ENROLLED';
ALTER TABLE product_images ADD COLUMN IF NOT EXISTS approved BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE product_images ADD COLUMN IF NOT EXISTS created_by VARCHAR(255);

-- Allow legacy image_path and embedding columns to be nullable for new BYTEA-stored images
ALTER TABLE product_images ALTER COLUMN image_path DROP NOT NULL;
ALTER TABLE product_images ALTER COLUMN embedding DROP NOT NULL;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'chk_product_images_source'
    ) THEN
        ALTER TABLE product_images
            ADD CONSTRAINT chk_product_images_source CHECK (source IN ('ENROLLED', 'CORRECTION'));
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_product_images_approved ON product_images(approved);
CREATE INDEX IF NOT EXISTS idx_product_images_source ON product_images(source);

-- Create product_image_embeddings table using pgvector(512)
CREATE TABLE IF NOT EXISTS product_image_embeddings (
    id BIGSERIAL PRIMARY KEY,
    product_id BIGINT NOT NULL,
    image_id BIGINT NOT NULL,
    variant VARCHAR(20) NOT NULL CHECK (variant IN ('original', 'dark', 'blur', 'rotate', 'zoom')),
    model VARCHAR(255) NOT NULL,
    embedding vector(512) NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_pie_product FOREIGN KEY (product_id) REFERENCES products(id) ON DELETE CASCADE,
    CONSTRAINT fk_pie_image FOREIGN KEY (image_id) REFERENCES product_images(id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_pie_product_id ON product_image_embeddings(product_id);
CREATE INDEX IF NOT EXISTS idx_pie_image_id ON product_image_embeddings(image_id);
CREATE INDEX IF NOT EXISTS idx_pie_model ON product_image_embeddings(model);
CREATE INDEX IF NOT EXISTS idx_pie_embedding_hnsw ON product_image_embeddings USING hnsw (embedding vector_cosine_ops);
