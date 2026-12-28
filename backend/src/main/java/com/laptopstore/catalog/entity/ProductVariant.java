package com.laptopstore.catalog.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "product_variants")
public class ProductVariant {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(name = "sku", nullable = false, unique = true, length = 64)
    private String sku;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cpu_id", nullable = false)
    private Cpu cpu;

    @Column(name = "ram_gb", nullable = false)
    private Integer ramGb;

    @Column(name = "ssd_gb", nullable = false)
    private Integer ssdGb;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "gpu_id", nullable = false)
    private Gpu gpu;

    @Column(name = "color", nullable = false)
    private String color;

    @Column(name = "list_price", nullable = false)
    private Long listPrice;

    @Column(name = "sale_price")
    private Long salePrice;

    @Column(name = "warranty_months", nullable = false)
    private Integer warrantyMonths;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    protected ProductVariant() {
    }

    public ProductVariant(
        Product product,
        String sku,
        Cpu cpu,
        Integer ramGb,
        Integer ssdGb,
        Gpu gpu,
        String color,
        Long listPrice,
        Long salePrice,
        Integer warrantyMonths,
        boolean active
    ) {
        this.product = product;
        this.sku = sku;
        this.cpu = cpu;
        this.ramGb = ramGb;
        this.ssdGb = ssdGb;
        this.gpu = gpu;
        this.color = color;
        this.listPrice = listPrice;
        this.salePrice = salePrice;
        this.warrantyMonths = warrantyMonths;
        this.active = active;
    }

    public Long getId() {
        return id;
    }

    public Product getProduct() {
        return product;
    }

    public String getSku() {
        return sku;
    }

    public void setSku(String sku) {
        this.sku = sku;
    }

    public Cpu getCpu() {
        return cpu;
    }

    public void setCpu(Cpu cpu) {
        this.cpu = cpu;
    }

    public Integer getRamGb() {
        return ramGb;
    }

    public void setRamGb(Integer ramGb) {
        this.ramGb = ramGb;
    }

    public Integer getSsdGb() {
        return ssdGb;
    }

    public void setSsdGb(Integer ssdGb) {
        this.ssdGb = ssdGb;
    }

    public Gpu getGpu() {
        return gpu;
    }

    public void setGpu(Gpu gpu) {
        this.gpu = gpu;
    }

    public String getColor() {
        return color;
    }

    public void setColor(String color) {
        this.color = color;
    }

    public Long getListPrice() {
        return listPrice;
    }

    public void setListPrice(Long listPrice) {
        this.listPrice = listPrice;
    }

    public Long getSalePrice() {
        return salePrice;
    }

    public void setSalePrice(Long salePrice) {
        this.salePrice = salePrice;
    }

    public Integer getWarrantyMonths() {
        return warrantyMonths;
    }

    public void setWarrantyMonths(Integer warrantyMonths) {
        this.warrantyMonths = warrantyMonths;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }
}
