package com.store.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;

import java.sql.Types;
import java.time.LocalDateTime;

@Entity
@Table(name = "product_images")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProductImage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(name = "image_path", length = 500)
    private String imagePath;

    @Column(columnDefinition = "TEXT")
    private String embedding;

    @Column(name = "content_type", length = 100)
    private String contentType;

    @JdbcTypeCode(Types.VARBINARY)
    @Column(name = "image", length = 10485760)
    private byte[] image;

    @JdbcTypeCode(Types.VARBINARY)
    @Column(name = "thumbnail", length = 10485760)
    private byte[] thumbnail;

    @Builder.Default
    @Column(name = "source", nullable = false, length = 20)
    private String source = "ENROLLED";

    @Builder.Default
    @Column(name = "approved", nullable = false)
    private boolean approved = true;

    @Column(name = "created_by", length = 255)
    private String createdBy;

    @Column(name = "is_primary", nullable = false)
    private boolean isPrimary;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
