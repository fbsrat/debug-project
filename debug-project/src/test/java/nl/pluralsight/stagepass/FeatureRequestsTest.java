package nl.pluralsight.stagepass;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Part 2 - Feature requests (bonus). Tests written from the acceptance criteria.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class FeatureRequestsTest {

    @Autowired
    private MockMvc mockMvc;

    private String booking(long concertId, int tickets) {
        return """
                {
                  "customerName": "Test Student",
                  "customerEmail": "test@example.com",
                  "concert": { "id": %d },
                  "numberOfTickets": %d
                }
                """.formatted(concertId, tickets);
    }

    // ---------- FEAT-01: overbooking protection ----------

    @Test
    void feat01_moreTicketsThanAvailable_returns409WithMessage() throws Exception {
        // Concert 4 has 15 seats left: book 10 (5 left), then try 6
        mockMvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON).content(booking(4, 10)))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON).content(booking(4, 6)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("Not enough seats")));

        // The rejected booking did not change the seat count
        mockMvc.perform(get("/api/concerts/4")).andExpect(jsonPath("$.availableSeats").value(5));
    }

    @Test
    void feat01_exactlyTheAvailableSeats_succeeds() throws Exception {
        // Concert 5 has exactly 10 seats left
        mockMvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON).content(booking(5, 10)))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/concerts/5")).andExpect(jsonPath("$.availableSeats").value(0));
    }

    // ---------- FEAT-02: concerts by artist ----------

    @Test
    void feat02_concertsByArtist_returnsOnlyThatArtist() throws Exception {
        mockMvc.perform(get("/api/concerts/artist/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[*].artist.name", everyItem(is("The Rolling Stones"))));
    }

    @Test
    void feat02_artistWithoutConcerts_returnsEmptyArray() throws Exception {
        mockMvc.perform(get("/api/concerts/artist/999"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // ---------- FEAT-03: upcoming concerts ----------

    @Test
    void feat03_upcoming_onlyFutureConcertsSortedByDate() throws Exception {
        String json = mockMvc.perform(get("/api/concerts/upcoming"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        List<String> dates = JsonPath.read(json, "$[*].date");
        assertFalse(dates.isEmpty());

        LocalDate today = LocalDate.now();
        LocalDate previous = LocalDate.MIN;
        for (String text : dates) {
            LocalDate date = LocalDate.parse(text);
            assertTrue(date.isAfter(today), "past concert returned: " + date);
            assertFalse(date.isBefore(previous), "not sorted ascending: " + dates);
            previous = date;
        }
    }

    // ---------- FEAT-04: concert booking summary ----------

    @Test
    void feat04_summary_showsSeatsAndRevenue() throws Exception {
        // Concert 3: 6000 seats, bookings of 4 x 65.00 and 2 x 65.00 in the seed data
        mockMvc.perform(get("/api/concerts/3/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.concertId").value(3))
                .andExpect(jsonPath("$.concertTitle").value("Tiësto Summer Bash"))
                .andExpect(jsonPath("$.totalSeats").value(6000))
                .andExpect(jsonPath("$.seatsBooked").value(6))
                .andExpect(jsonPath("$.availableSeats").value(5994))   // 6 + 5994 = 6000
                .andExpect(jsonPath("$.totalRevenue").value(390.00));
    }

    @Test
    void feat04_summary_updatesAfterNewBooking() throws Exception {
        mockMvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON).content(booking(3, 2)))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/concerts/3/summary"))
                .andExpect(jsonPath("$.seatsBooked").value(8))
                .andExpect(jsonPath("$.availableSeats").value(5992))  // still adds up to 6000
                .andExpect(jsonPath("$.totalRevenue").value(520.00));
    }

    @Test
    void feat04_summary_unknownConcert_returns404() throws Exception {
        mockMvc.perform(get("/api/concerts/9999/summary"))
                .andExpect(status().isNotFound());
    }

    // ---------- FEAT-05: input validation ----------

    @Test
    void feat05_invalidBookings_return400() throws Exception {
        String emptyName = booking(3, 2).replace("\"Test Student\"", "\"\"");
        String badEmail = booking(3, 2).replace("test@example.com", "not-an-email");

        mockMvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON).content(emptyName))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.customerName").exists());
        mockMvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON).content(badEmail))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.customerEmail").exists());
        mockMvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON).content(booking(3, 0)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON).content(booking(3, 11)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void feat05_concertInThePast_returns400() throws Exception {
        mockMvc.perform(post("/api/concerts").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Old Show",
                                  "date": "2020-01-01",
                                  "artist": { "id": 1 },
                                  "venue": { "id": 1 },
                                  "totalSeats": 100,
                                  "availableSeats": 100,
                                  "ticketPrice": 50.00
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.date").exists());
    }

    @Test
    void feat05_validInput_stillReturns201() throws Exception {
        mockMvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON).content(booking(3, 1)))
                .andExpect(status().isCreated());
    }
}
