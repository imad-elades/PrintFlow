package com.printflow.catalog.web;

import com.printflow.catalog.repository.ProductRepository;
import com.printflow.catalog.repository.ProductVariantRepository;
import com.printflow.catalog.web.dto.ProductVariantDto;
import com.printflow.catalog.web.error.NotFoundException;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/products/{productId}/variants")
public class ProductVariantsController {
    private final ProductRepository products;
    private final ProductVariantRepository variants;
    public ProductVariantsController(ProductRepository products, ProductVariantRepository variants) { this.products = products; this.variants = variants; }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public List<ProductVariantDto> list(@PathVariable UUID productId) {
        if (!products.existsById(productId)) throw new NotFoundException("Product " + productId + " not found");
        return variants.findByProductId(productId).stream().map(ProductVariantDto::from).toList();
    }
}
