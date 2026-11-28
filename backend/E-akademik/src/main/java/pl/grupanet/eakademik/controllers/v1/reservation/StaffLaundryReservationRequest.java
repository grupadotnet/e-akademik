package pl.grupanet.eakademik.controllers.v1.reservation;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.util.UUID;

@Schema(description = "Request payload for staff actions on a resident's laundry reservation")
record StaffLaundryReservationRequest(
        @Schema(description = "UUID of the resident who owns the reservation", example = "123e4567-e89b-12d3-a456-426614174000", requiredMode = Schema.RequiredMode.REQUIRED)
        UUID residentId,

        @Schema(description = "Reservation date (YYYY-MM-DD)", example = "2026-11-28", requiredMode = Schema.RequiredMode.REQUIRED)
        LocalDate date,

        @Schema(description = "Laundry room number", example = "211", requiredMode = Schema.RequiredMode.REQUIRED)
        String roomNumber,

        @Schema(description = "Zero-based time slot index for the room schedule", example = "0", requiredMode = Schema.RequiredMode.REQUIRED)
        int slotNumber
) {
    StaffLaundryReservationRequest {
        if (residentId == null) {
            throw new IllegalArgumentException("Resident ID is required");
        }
        if (date == null) {
            throw new IllegalArgumentException("Reservation date is required");
        }
        if (roomNumber == null) {
            throw new IllegalArgumentException("Room number is required");
        }
    }
}
