package com.aegismesh.inventory.catalogue.service;

import com.aegismesh.inventory.catalogue.api.dto.CreateMedicineRequest;
import com.aegismesh.inventory.catalogue.api.dto.MedicineResponse;
import com.aegismesh.inventory.catalogue.api.dto.UpdateMedicineRequest;
import com.aegismesh.inventory.catalogue.domain.Category;
import com.aegismesh.inventory.catalogue.domain.Medicine;
import com.aegismesh.inventory.catalogue.domain.MedicineForm;
import com.aegismesh.inventory.catalogue.event.MrpLoweredEvent;
import com.aegismesh.inventory.catalogue.repository.MedicineRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class MedicineServiceTest {

    private MedicineRepository medicineRepository;
    private CategoryService categoryService;
    private ApplicationEventPublisher eventPublisher;
    private MedicineService medicineService;

    private final Category painRelief =
            Category.builder().slug("pain-relief").name("Pain relief").build();
    private final Category allergy =
            Category.builder().slug("allergy").name("Allergy").build();


    @BeforeEach
    void setUp() {
        medicineRepository = mock(MedicineRepository.class);
        categoryService = mock(CategoryService.class);
        eventPublisher = mock(ApplicationEventPublisher.class);
        medicineService = new MedicineService(medicineRepository, categoryService, eventPublisher);

        when(medicineRepository.save(any(Medicine.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }


    @Test
    void createMedicine_savesActiveMedicineInItsCategory() {
        when(medicineRepository.existsByCode("PCM500")).thenReturn(false);
        when(categoryService.getCategoryEntity("pain-relief")).thenReturn(painRelief);

        MedicineResponse response = medicineService.createMedicine(
                createRequest("PCM500", "pain-relief", null)
        );

        assertThat(response.code()).isEqualTo("PCM500");
        assertThat(response.categorySlug()).isEqualTo("pain-relief");
        assertThat(response.maxRetailPrice()).isEqualByComparingTo("6.00");
        assertThat(response.active()).isTrue();
        // A missing prescriptionRequired defaults to false.
        assertThat(response.prescriptionRequired()).isFalse();
    }

    @Test
    void createMedicine_rejectsDuplicateCodeWithConflict() {
        when(medicineRepository.existsByCode("PCM500")).thenReturn(true);

        assertThatThrownBy(() -> medicineService.createMedicine(
                createRequest("PCM500", "pain-relief", null)
        ))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);

        verify(medicineRepository, never()).save(any());
    }

    @Test
    void createMedicine_rejectsUnknownCategoryWithNotFound() {
        when(medicineRepository.existsByCode("PCM500")).thenReturn(false);
        when(categoryService.getCategoryEntity("no-such"))
                .thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND, "Category not found: no-such"));

        assertThatThrownBy(() -> medicineService.createMedicine(
                createRequest("PCM500", "no-such", null)
        ))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);

        verify(medicineRepository, never()).save(any());
    }

    @Test
    void updateMedicine_replacesFieldsAndCanRemoveMrp() {
        Medicine existing = medicine("PCM500", true);
        when(medicineRepository.findByCode("PCM500")).thenReturn(Optional.of(existing));
        when(categoryService.getCategoryEntity("allergy")).thenReturn(allergy);

        MedicineResponse response = medicineService.updateMedicine(
                "PCM500",
                new UpdateMedicineRequest(
                        "Panadol Extra", "Paracetamol", "500mg", MedicineForm.TABLET,
                        "allergy", null, true, false
                )
        );

        assertThat(response.name()).isEqualTo("Panadol Extra");
        assertThat(response.categorySlug()).isEqualTo("allergy");
        assertThat(response.maxRetailPrice()).isNull();
        assertThat(response.prescriptionRequired()).isTrue();
        assertThat(response.active()).isFalse();
        // Removing the MRP is not lowering it.
        verify(eventPublisher, never()).publishEvent(any(Object.class));
    }

    @Test
    void updateMedicine_publishesEventOnlyWhenMrpIsLowered() {
        when(medicineRepository.findByCode("PCM500")).thenReturn(Optional.of(medicine("PCM500", true)));
        when(categoryService.getCategoryEntity("pain-relief")).thenReturn(painRelief);

        // 6.00 -> 7.00: raised, no event.
        medicineService.updateMedicine("PCM500", updateWithMrp("7.00"));
        verify(eventPublisher, never()).publishEvent(any(Object.class));

        // 7.00 -> 5.00: lowered, event with the new MRP.
        medicineService.updateMedicine("PCM500", updateWithMrp("5.00"));
        ArgumentCaptor<MrpLoweredEvent> event = ArgumentCaptor.forClass(MrpLoweredEvent.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(event.getValue().medicineCode()).isEqualTo("PCM500");
        assertThat(event.getValue().newMaxRetailPrice()).isEqualByComparingTo("5.00");
    }

    private UpdateMedicineRequest updateWithMrp(String mrp) {
        return new UpdateMedicineRequest(
                "Panadol 500mg", "Paracetamol", "500mg", MedicineForm.TABLET,
                "pain-relief", new BigDecimal(mrp), false, true
        );
    }

    @Test
    void getActiveMedicine_hidesInactiveMedicine() {
        when(medicineRepository.findByCode("PCM500"))
                .thenReturn(Optional.of(medicine("PCM500", false)));

        assertThatThrownBy(() -> medicineService.getActiveMedicine("PCM500"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }


    private CreateMedicineRequest createRequest(
            String code,
            String categorySlug,
            Boolean prescriptionRequired
    ) {
        return new CreateMedicineRequest(
                code, " Panadol 500mg ", "Paracetamol", "500mg", MedicineForm.TABLET,
                categorySlug, new BigDecimal("6.00"), prescriptionRequired
        );
    }

    private Medicine medicine(String code, boolean active) {
        return Medicine.builder()
                .code(code)
                .name("Panadol 500mg")
                .genericName("Paracetamol")
                .strength("500mg")
                .form(MedicineForm.TABLET)
                .category(painRelief)
                .maxRetailPrice(new BigDecimal("6.00"))
                .active(active)
                .build();
    }
}
