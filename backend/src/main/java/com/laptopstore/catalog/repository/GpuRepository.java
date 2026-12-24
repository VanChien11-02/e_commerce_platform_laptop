package com.laptopstore.catalog.repository;

import com.laptopstore.catalog.entity.Gpu;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GpuRepository extends JpaRepository<Gpu, Long> {
}
