package com.laptopstore.catalog.service;

import com.laptopstore.catalog.dto.AdminProductDetailResponse;
import com.laptopstore.catalog.dto.AdminProductSummaryResponse;
import com.laptopstore.catalog.dto.AdminVariantResponse;
import com.laptopstore.catalog.dto.CatalogFilter;
import com.laptopstore.catalog.dto.CatalogMetadataResponse;
import com.laptopstore.catalog.dto.CatalogProductMatchResponse;
import com.laptopstore.catalog.dto.ProductImageDto;
import com.laptopstore.catalog.dto.PublicProductDetailResponse;
import com.laptopstore.catalog.dto.SaveProductRequest;
import com.laptopstore.catalog.dto.SaveVariantRequest;
import com.laptopstore.catalog.dto.SkuInventoryRow;
import com.laptopstore.catalog.dto.VariantSnapshot;
import com.laptopstore.catalog.entity.Brand;
import com.laptopstore.catalog.entity.Category;
import com.laptopstore.catalog.entity.Cpu;
import com.laptopstore.catalog.entity.Gpu;
import com.laptopstore.catalog.entity.Product;
import com.laptopstore.catalog.entity.ProductImage;
import com.laptopstore.catalog.entity.ProductVariant;
import com.laptopstore.catalog.exception.CatalogErrorCode;
import com.laptopstore.catalog.repository.BrandRepository;
import com.laptopstore.catalog.repository.CatalogReadRepository;
import com.laptopstore.catalog.repository.CategoryRepository;
import com.laptopstore.catalog.repository.CpuRepository;
import com.laptopstore.catalog.repository.GpuRepository;
import com.laptopstore.catalog.repository.ProductImageRepository;
import com.laptopstore.catalog.repository.ProductRepository;
import com.laptopstore.catalog.repository.ProductVariantRepository;
import com.laptopstore.common.exception.AppException;
import jakarta.persistence.EntityManager;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class CatalogService {
    private final BrandRepository brandRepository;
    private final CategoryRepository categoryRepository;
    private final CpuRepository cpuRepository;
    private final GpuRepository gpuRepository;
    private final ProductRepository productRepository;
    private final ProductImageRepository productImageRepository;
    private final ProductVariantRepository variantRepository;
    private final CatalogReadRepository catalogReadRepository;
    private final EntityManager entityManager;

    public CatalogService(
        BrandRepository brandRepository,
        CategoryRepository categoryRepository,
        CpuRepository cpuRepository,
        GpuRepository gpuRepository,
        ProductRepository productRepository,
        ProductImageRepository productImageRepository,
        ProductVariantRepository variantRepository,
        CatalogReadRepository catalogReadRepository,
        EntityManager entityManager
    ) {
        this.brandRepository = brandRepository;
        this.categoryRepository = categoryRepository;
        this.cpuRepository = cpuRepository;
        this.gpuRepository = gpuRepository;
        this.productRepository = productRepository;
        this.productImageRepository = productImageRepository;
        this.variantRepository = variantRepository;
        this.catalogReadRepository = catalogReadRepository;
        this.entityManager = entityManager;
    }

    @Transactional(readOnly = true)
    public CatalogMetadataResponse getMetadata() {
        List<CatalogMetadataResponse.BrandItem> brands = brandRepository.findAll(Sort.by("name")).stream()
            .map(b -> new CatalogMetadataResponse.BrandItem(b.getId(), b.getName()))
            .toList();
        List<CatalogMetadataResponse.CategoryItem> categories = categoryRepository.findAll(Sort.by("name")).stream()
            .map(c -> new CatalogMetadataResponse.CategoryItem(c.getId(), c.getName()))
            .toList();
        List<CatalogMetadataResponse.CpuItem> cpus = cpuRepository.findAll(Sort.by("brand", "series", "model")).stream()
            .map(c -> new CatalogMetadataResponse.CpuItem(c.getId(), c.getBrand(), c.getSeries(), c.getModel()))
            .toList();
        List<CatalogMetadataResponse.GpuItem> gpus = gpuRepository.findAll(Sort.by("brand", "model")).stream()
            .map(g -> new CatalogMetadataResponse.GpuItem(g.getId(), g.getBrand(), g.getModel(), g.getType()))
            .toList();
        return new CatalogMetadataResponse(brands, categories, cpus, gpus);
    }

    @Transactional(readOnly = true)
    public List<CatalogProductMatchResponse> filterProducts(CatalogFilter filter) {
        return catalogReadRepository.findMatchingProducts(filter);
    }

    @Transactional(readOnly = true)
    public PublicProductDetailResponse getPublicProductDetail(String slug) {
        Product product = productRepository.findBySlug(slug)
            .filter(Product::isActive)
            .orElseThrow(() -> new AppException(CatalogErrorCode.CATALOG_NOT_FOUND));

        List<ProductVariant> activeVariants = variantRepository.findByProductIdOrderByIdAsc(product.getId()).stream()
            .filter(ProductVariant::isActive)
            .toList();
        List<Long> variantIds = activeVariants.stream().map(ProductVariant::getId).toList();
        Map<Long, SkuInventoryRow> invMap = catalogReadRepository.getInventoryByVariantIds(variantIds);

        List<PublicProductDetailResponse.PublicVariantItem> variantItems = activeVariants.stream()
            .map(v -> {
                SkuInventoryRow inv = invMap.get(v.getId());
                long availableQty = inv == null ? 0L : inv.availableQty();
                long effectivePrice = v.getSalePrice() != null ? v.getSalePrice() : v.getListPrice();
                return new PublicProductDetailResponse.PublicVariantItem(
                    v.getId(),
                    v.getSku(),
                    v.getCpu().getId(),
                    v.getCpu().getBrand(),
                    v.getCpu().getSeries(),
                    v.getCpu().getModel(),
                    v.getRamGb(),
                    v.getSsdGb(),
                    v.getGpu().getId(),
                    v.getGpu().getBrand(),
                    v.getGpu().getModel(),
                    v.getGpu().getType(),
                    v.getColor(),
                    v.getListPrice(),
                    v.getSalePrice(),
                    effectivePrice,
                    v.getWarrantyMonths(),
                    availableQty
                );
            })
            .toList();

        return new PublicProductDetailResponse(
            product.getId(),
            product.getSlug(),
            product.getName(),
            product.getBrand().getId(),
            product.getBrand().getName(),
            product.getDescription(),
            product.getScreen(),
            product.getWeightGrams(),
            sortedCategoryIds(product),
            mapImages(product),
            variantItems
        );
    }

    /**
     * Hợp đồng nội bộ cho TV2 (cart, checkout): truy vấn thẳng DB để tránh stale cache sau requireStock.
     */
    @Transactional(readOnly = true)
    public VariantSnapshot getVariantForOrder(Long variantId) {
        return catalogReadRepository.findVariantSnapshotById(variantId)
            .orElseThrow(() -> new AppException(CatalogErrorCode.CATALOG_NOT_FOUND));
    }

    @Transactional(readOnly = true)
    public List<AdminProductSummaryResponse> listAdminProducts() {
        List<Product> products = productRepository.findAll(Sort.by(Sort.Direction.ASC, "id"));
        if (products.isEmpty()) {
            return List.of();
        }
        List<Long> productIds = products.stream().map(Product::getId).toList();
        List<ProductVariant> allVariants = variantRepository.findByProductIdInOrderByIdAsc(productIds);
        List<Long> allVariantIds = allVariants.stream().map(ProductVariant::getId).toList();
        Map<Long, SkuInventoryRow> invMap = allVariantIds.isEmpty()
            ? Map.of()
            : catalogReadRepository.getInventoryByVariantIds(allVariantIds);
        Map<Long, List<ProductVariant>> variantsByProduct = allVariants.stream()
            .collect(java.util.stream.Collectors.groupingBy(v -> v.getProduct().getId()));

        return products.stream().map(product -> {
            List<ProductVariant> variants = variantsByProduct.getOrDefault(product.getId(), List.of());
            int activeCount = (int) variants.stream().filter(ProductVariant::isActive).count();
            long totalAvailable = variants.stream()
                .mapToLong(v -> {
                    SkuInventoryRow inv = invMap.get(v.getId());
                    return inv == null ? 0L : inv.availableQty();
                })
                .sum();
            String cover = product.getImages().isEmpty() ? null : product.getImages().get(0).getUrl();
            return new AdminProductSummaryResponse(
                product.getId(),
                product.getBrand().getId(),
                product.getBrand().getName(),
                product.getName(),
                product.getSlug(),
                product.getScreen(),
                product.getWeightGrams(),
                product.isActive(),
                product.getCreatedAt(),
                sortedCategoryIds(product),
                cover,
                variants.size(),
                activeCount,
                totalAvailable
            );
        }).toList();
    }

    @Transactional(readOnly = true)
    public AdminProductDetailResponse getAdminProductDetail(Long productId) {
        Product product = findProductOrThrow(productId);
        return toAdminProductDetail(product);
    }

    @Transactional
    public AdminProductDetailResponse createProduct(SaveProductRequest request) {
        String slug = request.slug().trim();
        if (productRepository.existsBySlug(slug)) {
            throw CatalogErrorCode.PRODUCT_SLUG_EXISTS.forField("slug");
        }
        Brand brand = findBrandOrThrow(request.brandId());
        Set<Category> categories = resolveCategories(request.categoryIds());
        validateImagePositions(request.images());

        Product product = new Product(
            brand,
            request.name().trim(),
            slug,
            request.description(),
            blankToNull(request.screen()),
            request.weightGrams(),
            request.active()
        );
        product.getCategories().addAll(categories);
        if (request.images() != null) {
            for (ProductImageDto img : request.images()) {
                product.getImages().add(new ProductImage(product, img.url().trim(), blankToNull(img.altText()), img.position()));
            }
        }
        Product saved = saveProductMappingConflict(product);
        return toAdminProductDetail(saved);
    }

    @Transactional
    public AdminProductDetailResponse updateProduct(Long productId, SaveProductRequest request) {
        Product product = findProductOrThrow(productId);
        String slug = request.slug().trim();
        if (productRepository.existsBySlugAndIdNot(slug, productId)) {
            throw CatalogErrorCode.PRODUCT_SLUG_EXISTS.forField("slug");
        }
        Brand brand = findBrandOrThrow(request.brandId());
        Set<Category> categories = resolveCategories(request.categoryIds());
        validateImagePositions(request.images());

        product.setBrand(brand);
        product.setName(request.name().trim());
        product.setSlug(slug);
        product.setDescription(request.description());
        product.setScreen(blankToNull(request.screen()));
        product.setWeightGrams(request.weightGrams());
        product.setActive(request.active());

        product.getCategories().clear();
        product.getCategories().addAll(categories);

        // Giữ nguyên collection instance (orphanRemoval=true), clear -> flush -> addAll để tránh lỗi UNIQUE(product_id, position).
        product.getImages().clear();
        productImageRepository.flush();
        if (request.images() != null) {
            for (ProductImageDto img : request.images()) {
                product.getImages().add(new ProductImage(product, img.url().trim(), blankToNull(img.altText()), img.position()));
            }
        }
        Product saved = saveProductMappingConflict(product);
        return toAdminProductDetail(saved);
    }

    @Transactional
    public AdminVariantResponse createVariant(Long productId, SaveVariantRequest request) {
        validatePrices(request.listPrice(), request.salePrice());
        Product product = findProductOrThrow(productId);
        String sku = request.sku().trim();
        String color = request.color().trim();

        if (variantRepository.existsBySku(sku)) {
            throw CatalogErrorCode.VARIANT_SKU_EXISTS.forField("sku");
        }
        Cpu cpu = findCpuOrThrow(request.cpuId());
        Gpu gpu = findGpuOrThrow(request.gpuId());
        if (variantRepository.existsConfig(productId, cpu.getId(), request.ramGb(), request.ssdGb(), gpu.getId(), color)) {
            throw new AppException(CatalogErrorCode.VARIANT_CONFIG_EXISTS);
        }

        ProductVariant variant = new ProductVariant(
            product,
            sku,
            cpu,
            request.ramGb(),
            request.ssdGb(),
            gpu,
            color,
            request.listPrice(),
            request.salePrice(),
            request.warrantyMonths(),
            request.active()
        );
        ProductVariant saved = saveVariantMappingConflict(variant);
        return toAdminVariantResponse(saved, null);
    }

    @Transactional
    public AdminVariantResponse updateVariant(Long variantId, SaveVariantRequest request) {
        validatePrices(request.listPrice(), request.salePrice());
        if (!catalogReadRepository.lockVariantForUpdate(variantId)) {
            throw new AppException(CatalogErrorCode.CATALOG_NOT_FOUND);
        }
        ProductVariant variant = variantRepository.findById(variantId)
            .orElseThrow(() -> new AppException(CatalogErrorCode.CATALOG_NOT_FOUND));

        String nextSku = request.sku().trim();
        String nextColor = request.color().trim();
        boolean identityChanged = !variant.getSku().equals(nextSku)
            || !variant.getCpu().getId().equals(request.cpuId())
            || !variant.getRamGb().equals(request.ramGb())
            || !variant.getSsdGb().equals(request.ssdGb())
            || !variant.getGpu().getId().equals(request.gpuId())
            || !normalizeColor(variant.getColor()).equals(normalizeColor(nextColor));

        if (identityChanged && catalogReadRepository.hasVariantHistory(variantId)) {
            throw new AppException(CatalogErrorCode.VARIANT_LOCKED_BY_HISTORY);
        }

        if (!variant.getSku().equals(nextSku) && variantRepository.existsBySkuAndIdNot(nextSku, variantId)) {
            throw CatalogErrorCode.VARIANT_SKU_EXISTS.forField("sku");
        }

        Cpu cpu = variant.getCpu().getId().equals(request.cpuId()) ? variant.getCpu() : findCpuOrThrow(request.cpuId());
        Gpu gpu = variant.getGpu().getId().equals(request.gpuId()) ? variant.getGpu() : findGpuOrThrow(request.gpuId());

        if (identityChanged && variantRepository.existsConfigExcludingId(
            variantId, variant.getProduct().getId(), cpu.getId(), request.ramGb(), request.ssdGb(), gpu.getId(), nextColor
        )) {
            throw new AppException(CatalogErrorCode.VARIANT_CONFIG_EXISTS);
        }

        variant.setSku(nextSku);
        variant.setCpu(cpu);
        variant.setRamGb(request.ramGb());
        variant.setSsdGb(request.ssdGb());
        variant.setGpu(gpu);
        variant.setColor(nextColor);
        variant.setListPrice(request.listPrice());
        variant.setSalePrice(request.salePrice());
        variant.setWarrantyMonths(request.warrantyMonths());
        variant.setActive(request.active());

        saveVariantMappingConflict(variant);
        Map<Long, SkuInventoryRow> invMap = catalogReadRepository.getInventoryByVariantIds(List.of(variantId));
        return toAdminVariantResponse(variant, invMap.get(variantId));
    }

    @Transactional
    public AdminVariantResponse setVariantActive(Long variantId, boolean active) {
        if (!catalogReadRepository.lockVariantForUpdate(variantId)) {
            throw new AppException(CatalogErrorCode.CATALOG_NOT_FOUND);
        }
        ProductVariant variant = variantRepository.findById(variantId)
            .orElseThrow(() -> new AppException(CatalogErrorCode.CATALOG_NOT_FOUND));
        entityManager.refresh(variant);
        variant.setActive(active);
        Map<Long, SkuInventoryRow> invMap = catalogReadRepository.getInventoryByVariantIds(List.of(variantId));
        return toAdminVariantResponse(variant, invMap.get(variantId));
    }

    private AdminProductDetailResponse toAdminProductDetail(Product product) {
        List<ProductVariant> variants = variantRepository.findByProductIdOrderByIdAsc(product.getId());
        List<Long> variantIds = variants.stream().map(ProductVariant::getId).toList();
        Map<Long, SkuInventoryRow> invMap = catalogReadRepository.getInventoryByVariantIds(variantIds);
        List<AdminVariantResponse> variantResponses = variants.stream()
            .map(v -> toAdminVariantResponse(v, invMap.get(v.getId())))
            .toList();
        return new AdminProductDetailResponse(
            product.getId(),
            product.getBrand().getId(),
            product.getBrand().getName(),
            product.getName(),
            product.getSlug(),
            product.getDescription(),
            product.getScreen(),
            product.getWeightGrams(),
            product.isActive(),
            product.getCreatedAt(),
            sortedCategoryIds(product),
            mapImages(product),
            variantResponses
        );
    }

    private AdminVariantResponse toAdminVariantResponse(ProductVariant v, SkuInventoryRow inv) {
        long onHand = inv == null ? 0L : inv.onHand();
        long temporaryQty = inv == null ? 0L : inv.temporaryQty();
        long confirmedQty = inv == null ? 0L : inv.confirmedQty();
        long availableQty = inv == null ? 0L : inv.availableQty();
        long effectivePrice = v.getSalePrice() != null ? v.getSalePrice() : v.getListPrice();
        return new AdminVariantResponse(
            v.getId(),
            v.getProduct().getId(),
            v.getSku(),
            v.getCpu().getId(),
            v.getCpu().getBrand(),
            v.getCpu().getSeries(),
            v.getCpu().getModel(),
            v.getRamGb(),
            v.getSsdGb(),
            v.getGpu().getId(),
            v.getGpu().getBrand(),
            v.getGpu().getModel(),
            v.getGpu().getType(),
            v.getColor(),
            v.getListPrice(),
            v.getSalePrice(),
            effectivePrice,
            v.getWarrantyMonths(),
            v.isActive(),
            onHand,
            temporaryQty,
            confirmedQty,
            availableQty
        );
    }

    private Set<Category> resolveCategories(List<Long> rawIds) {
        Set<Long> uniqueIds = new LinkedHashSet<>(rawIds);
        List<Category> found = categoryRepository.findAllById(uniqueIds);
        if (found.size() != uniqueIds.size()) {
            throw CatalogErrorCode.INVALID_CATEGORY.forField("categoryIds");
        }
        return new LinkedHashSet<>(found);
    }

    private void validateImagePositions(List<ProductImageDto> images) {
        if (images == null || images.isEmpty()) {
            return;
        }
        Set<Integer> seen = new HashSet<>();
        for (ProductImageDto img : images) {
            if (!seen.add(img.position())) {
                throw CatalogErrorCode.INVALID_IMAGE_POSITION.forField("images");
            }
        }
    }

    private void validatePrices(Long listPrice, Long salePrice) {
        if (salePrice != null && (salePrice <= 0 || salePrice >= listPrice)) {
            throw CatalogErrorCode.INVALID_PRICE.forField("salePrice");
        }
    }

    private List<Long> sortedCategoryIds(Product product) {
        return product.getCategories().stream()
            .map(Category::getId)
            .sorted()
            .toList();
    }

    private List<ProductImageDto> mapImages(Product product) {
        return product.getImages().stream()
            .sorted(Comparator.comparingInt(ProductImage::getPosition))
            .map(img -> new ProductImageDto(img.getId(), img.getUrl(), img.getAltText(), img.getPosition()))
            .toList();
    }

    private static String uniqueConstraintName(DataIntegrityViolationException ex) {
        Throwable cause = ex.getCause();
        while (cause != null) {
            if (cause instanceof ConstraintViolationException cve && "23505".equals(cve.getSQLState())) {
                return cve.getConstraintName();
            }
            cause = cause.getCause();
        }
        return null;
    }

    private Product saveProductMappingConflict(Product product) {
        try {
            return productRepository.saveAndFlush(product);
        } catch (DataIntegrityViolationException ex) {
            if ("products_slug_key".equals(uniqueConstraintName(ex))) {
                throw CatalogErrorCode.PRODUCT_SLUG_EXISTS.forField("slug");
            }
            throw ex;
        }
    }

    private ProductVariant saveVariantMappingConflict(ProductVariant variant) {
        try {
            return variantRepository.saveAndFlush(variant);
        } catch (DataIntegrityViolationException ex) {
            String constraint = uniqueConstraintName(ex);
            if ("product_variants_sku_key".equals(constraint)) {
                throw CatalogErrorCode.VARIANT_SKU_EXISTS.forField("sku");
            }
            if ("variant_config_unique".equals(constraint)) {
                throw new AppException(CatalogErrorCode.VARIANT_CONFIG_EXISTS, ex);
            }
            throw ex;
        }
    }

    private Product findProductOrThrow(Long id) {
        return productRepository.findById(id)
            .orElseThrow(() -> new AppException(CatalogErrorCode.CATALOG_NOT_FOUND));
    }

    private Brand findBrandOrThrow(Long id) {
        return brandRepository.findById(id)
            .orElseThrow(() -> CatalogErrorCode.INVALID_BRAND.forField("brandId"));
    }

    private Cpu findCpuOrThrow(Long id) {
        return cpuRepository.findById(id)
            .orElseThrow(() -> CatalogErrorCode.INVALID_CPU.forField("cpuId"));
    }

    private Gpu findGpuOrThrow(Long id) {
        return gpuRepository.findById(id)
            .orElseThrow(() -> CatalogErrorCode.INVALID_GPU.forField("gpuId"));
    }

    private String normalizeColor(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
