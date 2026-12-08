package com.aegismesh.inventory.stock.messaging;

import com.aegismesh.inventory.stock.messaging.event.MedicineRequestCancelledEvent;
import com.aegismesh.inventory.stock.service.ReservationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/*
 * Saga compensation: release stock when a patient cancels.
 *
 * The consumer's default event type in
 * application.properties is MedicineRequestCreatedEvent,
 * so this listener overrides it for its own topic.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MedicineRequestCancelledListener {

    private final ReservationService reservationService;

    @KafkaListener(
            topics = KafkaTopics.REQUEST_CANCELLED,
            properties = {
                    "spring.json.value.default.type="
                            + "com.aegismesh.inventory.stock.messaging.event.MedicineRequestCancelledEvent"
            }
    )
    public void onRequestCancelled(
            MedicineRequestCancelledEvent event
    ) {

        log.info(
                "Request {} was cancelled, releasing its stock",
                event.requestNumber()
        );

        reservationService.releaseReservationForRequest(
                event.requestId()
        );
    }
}
