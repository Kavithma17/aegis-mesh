package com.aegismesh.inventory.catalogue.service;

import com.aegismesh.inventory.catalogue.api.dto.CategoryResponse;
import com.aegismesh.inventory.catalogue.api.dto.CreateCategoryRequest;
import com.aegismesh.inventory.catalogue.api.dto.UpdateCategoryRequest;
import com.aegismesh.inventory.catalogue.domain.Category;
import com.aegismesh.inventory.catalogue.repository.CategoryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/*
 * Categories patients browse by. Managed by the super admin.
 */
@Service
@RequiredArgsConstructor
public class CategoryService {

    private final CategoryRepository categoryRepository;


    @Transactional
    public CategoryResponse createCategory(
            CreateCategoryRequest request
    ) {

        if (categoryRepository.existsBySlug(request.slug())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Category already exists: " + request.slug()
            );
        }

        Category category = Category.builder()
                .slug(request.slug())
                .name(request.name().trim())
                .build();

        return toCategoryResponse(
                categoryRepository.save(category)
        );
    }


    @Transactional
    public CategoryResponse updateCategory(
            String slug,
            UpdateCategoryRequest request
    ) {

        Category category = getCategoryEntity(slug);

        category.setName(request.name().trim());

        return toCategoryResponse(category);
    }


    @Transactional(readOnly = true)
    public List<CategoryResponse> getCategories() {

        return categoryRepository.findAllByOrderByNameAsc()
                .stream()
                .map(this::toCategoryResponse)
                .toList();
    }


    /*
     * Used by MedicineService to attach a medicine to its category.
     * Throws 404 when the slug is unknown.
     */
    @Transactional(readOnly = true)
    public Category getCategoryEntity(String slug) {

        return categoryRepository
                .findBySlug(slug)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Category not found: " + slug
                        )
                );
    }


    private CategoryResponse toCategoryResponse(
            Category category
    ) {

        return new CategoryResponse(
                category.getId(),
                category.getSlug(),
                category.getName()
        );
    }
}
