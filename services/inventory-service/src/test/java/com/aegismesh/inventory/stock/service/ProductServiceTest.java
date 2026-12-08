package com.aegismesh.inventory.stock.service;

import com.aegismesh.inventory.catalogue.domain.Category;
import com.aegismesh.inventory.catalogue.domain.Medicine;
import com.aegismesh.inventory.catalogue.domain.MedicineForm;
import com.aegismesh.inventory.catalogue.event.MrpLoweredEvent;
import com.aegismesh.inventory.catalogue.service.MedicineService;
import com.aegismesh.inventory.stock.api.dto.ProductResponse;
import com.aegismesh.inventory.stock.api.dto.UpsertProductRequest;
import com.aegismesh.inventory.stock.domain.Pharmacy;
import com.aegismesh.inventory.stock.domain.PharmacyProduct;
import com.aegismesh.inventory.stock.repository.PharmacyProductRepository;
import com.aegismesh.inventory.stock.repository.PharmacyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ProductServiceTest {

    private PharmacyProductRepository productRepository;
    private ProductService productService;

    private final Pharmacy pharmacy =
            Pharmacy.builder().code("PH001").name("City Pharmacy").location("Colombo").active(true).build();
    private Medicine panadol;


    @BeforeEach
    void setUp() {
        PharmacyRepository pharmacyRepository = mock(PharmacyRepository.class);
        MedicineService medicineService = mock(MedicineService.class);
        productRepository = mock(PharmacyProductRepository.class);
        productService = new ProductService(pharmacyRepository, productRepository, medicineService);

        panadol = Medicine.builder()
                .code("PCM500").name("Panadol 500mg").genericName("Paracetamol").strength("500mg")
                .form(MedicineForm.TABLET)
                .category(Category.builder().slug("pain-relief").name("Pain relief").build())
                .maxRetailPrice(new BigDecimal("6.00"))
                .active(true)
                .build();

        when(pharmacyRepository.findByCode("PH001")).thenReturn(Optional.of(pharmacy));
        when(medicineService.getMedicineEntity("PCM500")).thenReturn(panadol);
        when(productRepository.findByPharmacy_CodeAndMedicine_Code("PH001", "PCM500")).thenReturn(Optional.empty());
        when(productRepository.save(any(PharmacyProduct.class))).thenAnswer(i -> i.getArgument(0));
    }


    @Test
    void upsert_listsNewProductAtOrBelowMrp() {
        ProductResponse response = productService.upsertProduct("PH001", "PCM500", request("6.00", 100, true));

        assertThat(response.price()).isEqualByComparingTo("6.00");
        assertThat(response.availableQuantity()).isEqualTo(100);
        assertThat(response.listed()).isTrue();
    }

    @Test
    void upsert_rejectsPriceAboveMrp() {
        assertStatus(() -> productService.upsertProduct("PH001", "PCM500", request("6.01", 100, true)),
                HttpStatus.BAD_REQUEST);
    }

    @Test
    void upsert_rejectsListingWithoutPrice() {
        assertStatus(() -> productService.upsertProduct("PH001", "PCM500", request(null, 100, true)),
                HttpStatus.BAD_REQUEST);
    }

    @Test
    void upsert_allowsUnlistedProductWithoutPrice() {
        ProductResponse response = productService.upsertProduct("PH001", "PCM500", request(null, 5, false));

        assertThat(response.price()).isNull();
        assertThat(response.listed()).isFalse();
    }

    @Test
    void upsert_keepsCurrentPriceWhenOmitted() {
        existingProduct("5.50", 10, 0);

        ProductResponse response = productService.upsertProduct("PH001", "PCM500", request(null, 20, true));

        assertThat(response.price()).isEqualByComparingTo("5.50");
        assertThat(response.onHandQuantity()).isEqualTo(20);
    }

    @Test
    void upsert_rejectsOnHandBelowReserved() {
        existingProduct("5.50", 10, 7);

        assertStatus(() -> productService.upsertProduct("PH001", "PCM500", request(null, 5, true)),
                HttpStatus.CONFLICT);
    }

    @Test
    void upsert_rejectsListingInactiveMedicine() {
        panadol.setActive(false);

        assertStatus(() -> productService.upsertProduct("PH001", "PCM500", request("5.00", 10, true)),
                HttpStatus.CONFLICT);
    }

    @Test
    void mrpLowered_capsPricesAboveNewMrp() {
        PharmacyProduct overpriced = PharmacyProduct.builder()
                .pharmacy(pharmacy).medicine(panadol).price(new BigDecimal("6.00")).build();
        when(productRepository.findByMedicine_IdAndPriceGreaterThan(any(), any()))
                .thenReturn(List.of(overpriced));

        productService.onMrpLowered(new MrpLoweredEvent(panadol.getId(), "PCM500", new BigDecimal("5.00")));

        assertThat(overpriced.getPrice()).isEqualByComparingTo("5.00");
    }


    private UpsertProductRequest request(String price, int onHand, boolean listed) {
        return new UpsertProductRequest(price == null ? null : new BigDecimal(price), onHand, listed);
    }

    private void existingProduct(String price, int onHand, int reserved) {
        PharmacyProduct product = PharmacyProduct.builder()
                .pharmacy(pharmacy).medicine(panadol).price(new BigDecimal(price))
                .onHandQuantity(onHand).reservedQuantity(reserved).listed(true).build();
        when(productRepository.findByPharmacy_CodeAndMedicine_Code("PH001", "PCM500"))
                .thenReturn(Optional.of(product));
    }

    private void assertStatus(Runnable call, HttpStatus status) {
        assertThatThrownBy(call::run)
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode())
                .isEqualTo(status);
        verify(productRepository, never()).save(any());
    }
}
