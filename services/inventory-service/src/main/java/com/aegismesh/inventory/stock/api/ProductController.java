package com.aegismesh.inventory.stock.api;

import com.aegismesh.inventory.stock.api.dto.ProductResponse;
import com.aegismesh.inventory.stock.api.dto.UpsertProductRequest;
import com.aegismesh.inventory.stock.service.ProductService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/*
 * Pharmacy products: public browsing and search, and the
 * pharmacy admin's endpoints for listing medicines.
 *
 * The admin endpoints are not secured yet. Keycloak (build
 * step 6) will allow a pharmacy admin only their own pharmacy.
 */
@RestController
@RequestMapping("/api/inventory")
@RequiredArgsConstructor
public class ProductController {

    private final ProductService productService;

    // e.g. GET /api/inventory/pharmacies/PH001/products?category=pain-relief
    @GetMapping("/pharmacies/{pharmacyCode}/products")
    public List<ProductResponse> getVisibleProducts(
            @PathVariable String pharmacyCode,
            @RequestParam(name = "category", required = false) String categorySlug) {
        return productService.getVisibleProducts(pharmacyCode, categorySlug);
    }

    // e.g. GET /api/inventory/search?q=paracetamol
    @GetMapping("/search")
    public List<ProductResponse> search(@RequestParam(name = "q", defaultValue = "") String query) {
        return productService.search(query);
    }

    @GetMapping("/admin/pharmacies/{pharmacyCode}/products")
    public List<ProductResponse> getAllProducts(@PathVariable String pharmacyCode) {
        return productService.getAllProducts(pharmacyCode);
    }

    @PutMapping("/admin/pharmacies/{pharmacyCode}/products/{medicineCode}")
    public ProductResponse upsertProduct(
            @PathVariable String pharmacyCode,
            @PathVariable String medicineCode,
            @Valid @RequestBody UpsertProductRequest request) {
        return productService.upsertProduct(pharmacyCode, medicineCode, request);
    }
}
