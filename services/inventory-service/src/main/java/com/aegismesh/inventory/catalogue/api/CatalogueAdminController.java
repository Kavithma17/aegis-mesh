package com.aegismesh.inventory.catalogue.api;

import com.aegismesh.inventory.catalogue.api.dto.CategoryResponse;
import com.aegismesh.inventory.catalogue.api.dto.CreateCategoryRequest;
import com.aegismesh.inventory.catalogue.api.dto.CreateMedicineRequest;
import com.aegismesh.inventory.catalogue.api.dto.MedicineResponse;
import com.aegismesh.inventory.catalogue.api.dto.UpdateCategoryRequest;
import com.aegismesh.inventory.catalogue.api.dto.UpdateMedicineRequest;
import com.aegismesh.inventory.catalogue.service.CategoryService;
import com.aegismesh.inventory.catalogue.service.MedicineService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/*
 * Super admin: manage categories and the master catalogue.
 *
 * Not secured yet. Keycloak (build step 6) will restrict
 * /api/inventory/admin/** to the SUPER_ADMIN role.
 */
@RestController
@RequestMapping("/api/inventory/admin")
@RequiredArgsConstructor
public class CatalogueAdminController {

    private final CategoryService categoryService;
    private final MedicineService medicineService;


    @PostMapping("/categories")
    @ResponseStatus(HttpStatus.CREATED)
    public CategoryResponse createCategory(
            @Valid
            @RequestBody
            CreateCategoryRequest request
    ) {
        return categoryService.createCategory(request);
    }

    @PutMapping("/categories/{slug}")
    public CategoryResponse updateCategory(
            @PathVariable String slug,
            @Valid
            @RequestBody
            UpdateCategoryRequest request
    ) {
        return categoryService.updateCategory(slug, request);
    }

    @GetMapping("/medicines")
    public List<MedicineResponse> getAllMedicines() {
        return medicineService.getAllMedicines();
    }

    @PostMapping("/medicines")
    @ResponseStatus(HttpStatus.CREATED)
    public MedicineResponse createMedicine(
            @Valid
            @RequestBody
            CreateMedicineRequest request
    ) {
        return medicineService.createMedicine(request);
    }

    @PutMapping("/medicines/{code}")
    public MedicineResponse updateMedicine(
            @PathVariable String code,
            @Valid
            @RequestBody
            UpdateMedicineRequest request
    ) {
        return medicineService.updateMedicine(code, request);
    }
}
