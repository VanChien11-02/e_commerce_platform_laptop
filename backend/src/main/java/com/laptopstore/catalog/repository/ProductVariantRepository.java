package com.laptopstore.catalog.repository;

import com.laptopstore.catalog.entity.ProductVariant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface ProductVariantRepository extends JpaRepository<ProductVariant, Long> {
    List<ProductVariant> findByProductIdOrderByIdAsc(Long productId);

    List<ProductVariant> findByProductIdInOrderByIdAsc(Collection<Long> productIds);

    boolean existsBySku(String sku);

    boolean existsBySkuAndIdNot(String sku, Long id);

    @Query("""
        select count(v) > 0 from ProductVariant v
        where v.product.id = :productId
          and v.cpu.id = :cpuId
          and v.ramGb = :ramGb
          and v.ssdGb = :ssdGb
          and v.gpu.id = :gpuId
          and lower(trim(v.color)) = lower(trim(:color))
        """)
    boolean existsConfig(
        @Param("productId") Long productId,
        @Param("cpuId") Long cpuId,
        @Param("ramGb") Integer ramGb,
        @Param("ssdGb") Integer ssdGb,
        @Param("gpuId") Long gpuId,
        @Param("color") String color
    );

    @Query("""
        select count(v) > 0 from ProductVariant v
        where v.id <> :excludeId
          and v.product.id = :productId
          and v.cpu.id = :cpuId
          and v.ramGb = :ramGb
          and v.ssdGb = :ssdGb
          and v.gpu.id = :gpuId
          and lower(trim(v.color)) = lower(trim(:color))
        """)
    boolean existsConfigExcludingId(
        @Param("excludeId") Long excludeId,
        @Param("productId") Long productId,
        @Param("cpuId") Long cpuId,
        @Param("ramGb") Integer ramGb,
        @Param("ssdGb") Integer ssdGb,
        @Param("gpuId") Long gpuId,
        @Param("color") String color
    );
}
