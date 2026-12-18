package nl.pluralsight.stagepass.dto;

import java.math.BigDecimal;

/**
 * FEAT-04: booking statistics for one concert.
 * A record is an immutable data class: Java generates the constructor, getters (concertId(), ...),
 * equals, hashCode and toString. Jackson turns it into JSON with these field names.
 */
public record ConcertSummary(
        Long concertId,
        String concertTitle,
        int totalSeats,
        int seatsBooked,
        int availableSeats,
        BigDecimal totalRevenue
) {
}
