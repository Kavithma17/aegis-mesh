package com.aegismesh.request.service;

import com.aegismesh.request.dto.CreateMedicineRequestDto;
import com.aegismesh.request.dto.MedicineRequestItemDto;
import com.aegismesh.request.dto.MedicineRequestResponse;
import com.aegismesh.request.entity.MedicineRequest;
import com.aegismesh.request.entity.MedicineRequestItem;
import com.aegismesh.request.entity.RequestStatus;
import com.aegismesh.request.event.MedicineRequestCreatedEvent;
import com.aegismesh.request.event.ReservedItemEvent;
import com.aegismesh.request.event.StockReservationResultEvent;
import com.aegismesh.request.messaging.RequestEventPublisher;
import com.aegismesh.request.repository.MedicineRequestRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class MedicineRequestServiceTest {

    private MedicineRequestRepository requestRepository;
    private RequestEventPublisher eventPublisher;
    private MedicineRequestService requestService;

    @BeforeEach
    void setUp() {
        requestRepository = mock(MedicineRequestRepository.class);
        eventPublisher = mock(RequestEventPublisher.class);
        requestService = new MedicineRequestService(requestRepository, eventPublisher);

        when(requestRepository.save(any(MedicineRequest.class))).thenAnswer(i -> i.getArgument(0));
    }

    @Test
    void createRequest_hasNoPriceAndSendsExpectedPriceOnlyInEvent() {
        MedicineRequestResponse response = requestService.createRequest(new CreateMedicineRequestDto(
                "patient-1", "PH001",
                List.of(new MedicineRequestItemDto("PCM500", 2, new BigDecimal("6.00")))));

        assertThat(response.status()).isEqualTo(RequestStatus.CREATED);
        assertThat(response.totalAmount()).isNull();
        assertThat(response.items().get(0).unitPrice()).isNull();
        assertThat(response.items().get(0).lineTotal()).isNull();

        ArgumentCaptor<MedicineRequestCreatedEvent> event = ArgumentCaptor.forClass(MedicineRequestCreatedEvent.class);
        verify(eventPublisher).publishRequestCreated(event.capture());
        assertThat(event.getValue().items().get(0).expectedUnitPrice()).isEqualByComparingTo("6.00");
    }

    @Test
    void reservedResult_fillsServerNamesPricesAndTotal() {
        MedicineRequest request = pendingRequest();

        requestService.applyReservationResult(result(request, "RESERVED", null,
                List.of(new ReservedItemEvent("PCM500", "Panadol 500mg", 2, new BigDecimal("6.00"))),
                new BigDecimal("12.00")));

        MedicineRequestItem item = request.getItems().get(0);
        assertThat(request.getStatus()).isEqualTo(RequestStatus.STOCK_RESERVED);
        assertThat(item.getMedicineName()).isEqualTo("Panadol 500mg");
        assertThat(item.getUnitPrice()).isEqualByComparingTo("6.00");
        assertThat(item.getLineTotal()).isEqualByComparingTo("12.00");
        assertThat(request.getTotalAmount()).isEqualByComparingTo("12.00");
    }

    @Test
    void rejectedResult_keepsNoPriceAndStoresReason() {
        MedicineRequest request = pendingRequest();

        requestService.applyReservationResult(result(request, "REJECTED",
                "Price of PCM500 changed from 5.50 to 6.00", List.of(), null));

        assertThat(request.getStatus()).isEqualTo(RequestStatus.STOCK_REJECTED);
        assertThat(request.getStatusReason()).isEqualTo("Price of PCM500 changed from 5.50 to 6.00");
        assertThat(request.getTotalAmount()).isNull();
        assertThat(request.getItems().get(0).getUnitPrice()).isNull();
    }

    private MedicineRequest pendingRequest() {
        MedicineRequest request = MedicineRequest.builder()
                .id(UUID.randomUUID())
                .requestNumber("MED-TEST")
                .patientId("patient-1")
                .pharmacyCode("PH001")
                .status(RequestStatus.CREATED)
                .build();
        request.addItem(MedicineRequestItem.builder().medicineCode("PCM500").quantity(2).build());
        when(requestRepository.findById(request.getId())).thenReturn(Optional.of(request));
        return request;
    }

    private StockReservationResultEvent result(MedicineRequest request, String status, String reason,
                                               List<ReservedItemEvent> items, BigDecimal total) {
        return new StockReservationResultEvent(UUID.randomUUID(), request.getId(), "RES-TEST",
                status, reason, items, total, Instant.now());
    }
}
