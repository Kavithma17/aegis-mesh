package com.aegismesh.inventory.stock.service;

import com.aegismesh.inventory.catalogue.domain.Medicine;
import com.aegismesh.inventory.stock.api.dto.CreateReservationRequest;
import com.aegismesh.inventory.stock.api.dto.ReservationItemRequest;
import com.aegismesh.inventory.stock.api.dto.ReservationResponse;
import com.aegismesh.inventory.stock.domain.Pharmacy;
import com.aegismesh.inventory.stock.domain.PharmacyProduct;
import com.aegismesh.inventory.stock.domain.ReservationStatus;
import com.aegismesh.inventory.stock.domain.StockReservation;
import com.aegismesh.inventory.stock.repository.PharmacyProductRepository;
import com.aegismesh.inventory.stock.repository.PharmacyRepository;
import com.aegismesh.inventory.stock.repository.StockReservationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ReservationServiceTest {

    private ReservationService reservationService;
    private PharmacyProduct panadol;

    @BeforeEach
    void setUp() {
        PharmacyRepository pharmacyRepository = mock(PharmacyRepository.class);
        PharmacyProductRepository productRepository = mock(PharmacyProductRepository.class);
        StockReservationRepository reservationRepository = mock(StockReservationRepository.class);
        reservationService = new ReservationService(pharmacyRepository, productRepository, reservationRepository);

        Pharmacy pharmacy = Pharmacy.builder().code("PH001").name("City Pharmacy").location("Colombo").active(true).build();
        panadol = PharmacyProduct.builder()
                .pharmacy(pharmacy)
                .medicine(Medicine.builder().code("PCM500").name("Panadol 500mg").active(true).build())
                .price(new BigDecimal("6.00"))
                .onHandQuantity(10)
                .reservedQuantity(0)
                .listed(true)
                .build();

        when(pharmacyRepository.findByCode("PH001")).thenReturn(Optional.of(pharmacy));
        when(productRepository.findForUpdate("PH001", "PCM500")).thenReturn(Optional.of(panadol));
        when(reservationRepository.findByRequestId(any())).thenReturn(Optional.empty());
        when(reservationRepository.save(any(StockReservation.class))).thenAnswer(i -> i.getArgument(0));
    }

    @Test
    void reserve_copiesServerPriceAndNameAndTotal() {
        ReservationResponse response = reserve(null);

        assertThat(response.status()).isEqualTo(ReservationStatus.RESERVED);
        assertThat(response.items().get(0).medicineName()).isEqualTo("Panadol 500mg");
        assertThat(response.items().get(0).unitPrice()).isEqualByComparingTo("6.00");
        assertThat(response.totalAmount()).isEqualByComparingTo("12.00");
        assertThat(panadol.getReservedQuantity()).isEqualTo(2);
    }

    @Test
    void reserve_succeedsWhenExpectedPriceMatches() {
        ReservationResponse response = reserve("6.0");   // same value, different scale

        assertThat(response.status()).isEqualTo(ReservationStatus.RESERVED);
    }

    @Test
    void reserve_rejectsWhenPriceChangedSincePatientSawIt() {
        ReservationResponse response = reserve("5.50");

        assertThat(response.status()).isEqualTo(ReservationStatus.REJECTED);
        assertThat(response.rejectionReason()).isEqualTo("Price of PCM500 changed from 5.50 to 6.00");
        assertThat(response.totalAmount()).isNull();
        assertThat(response.items().get(0).unitPrice()).isNull();
        assertThat(panadol.getReservedQuantity()).isZero();
    }

    @Test
    void laterPriceChange_doesNotAffectExistingReservation() {
        ReservationResponse response = reserve(null);

        panadol.setPrice(new BigDecimal("7.00"));

        assertThat(response.items().get(0).unitPrice()).isEqualByComparingTo("6.00");
    }

    private ReservationResponse reserve(String expectedUnitPrice) {
        return reservationService.createReservation(new CreateReservationRequest(
                UUID.randomUUID(),
                "PH001",
                List.of(new ReservationItemRequest(
                        "PCM500", 2, expectedUnitPrice == null ? null : new BigDecimal(expectedUnitPrice)))));
    }
}
