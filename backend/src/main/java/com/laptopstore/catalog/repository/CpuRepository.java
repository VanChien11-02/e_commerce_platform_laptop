package com.laptopstore.catalog.repository;

import com.laptopstore.catalog.entity.Cpu;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CpuRepository extends JpaRepository<Cpu, Long> {
}
