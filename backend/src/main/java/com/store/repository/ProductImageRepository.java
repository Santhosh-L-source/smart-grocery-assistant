package com.store.repository;

import com.store.entity.ProductImage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ProductImageRepository extends JpaRepository<ProductImage, Long> {

    List<ProductImage> findByProductId(Long productId);

    List<ProductImage> findByProductIdAndIsPrimaryTrue(Long productId);

    @Query("SELECT pi FROM ProductImage pi JOIN FETCH pi.product p WHERE p.active = true")
    List<ProductImage> findAllActiveProductImages();
}
