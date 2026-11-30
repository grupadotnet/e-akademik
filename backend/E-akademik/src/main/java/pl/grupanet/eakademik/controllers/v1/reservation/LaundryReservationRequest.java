package pl.grupanet.eakademik.controllers.v1.reservation;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;

@Schema(description = "Request payload for creating a laundry room reservation")
record LaundryReservationRequest(
        @Schema(description = "Reservation date (YYYY-MM-DD)", example = "2026-11-28", requiredMode = Schema.RequiredMode.REQUIRED)
        LocalDate date,

        @Schema(description = "Laundry room number", example = "211", requiredMode = Schema.RequiredMode.REQUIRED)
        String roomNumber,

        @Schema(description = "Zero-based time slot index for the room schedule", example = "0", requiredMode = Schema.RequiredMode.REQUIRED)
        int slotNumber
) {
    LaundryReservationRequest {
        if (date == null) {
            throw new IllegalArgumentException("Reservation date is required");
        }
        if (roomNumber == null) {
            throw new IllegalArgumentException("Room number is required");
        }
    }
}
