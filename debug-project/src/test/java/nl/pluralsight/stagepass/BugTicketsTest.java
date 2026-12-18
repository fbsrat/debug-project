package nl.pluralsight.stagepass;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Part 1 - Bug tickets. One test (or a few) per ticket, written from the acceptance criteria.
 * The full application runs against H2 with the seed data from data.sql.
 * {@code @Transactional} rolls back every test, so each test starts with the same seed data.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class BugTicketsTest {

    @Autowired
    private MockMvc mockMvc;

    private static final String BOOKING_CONCERT_3 = """
            {
              "customerName": "Test Student",
              "customerEmail": "test@example.com",
              "concert": { "id": 3 },
              "numberOfTickets": 2
            }
            """;

    // ---------- BUG-01: POST returns 201 Created ----------

    @Test
    void bug01_postBooking_returns201() throws Exception {
        mockMvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON).content(BOOKING_CONCERT_3))
                .andExpect(status().isCreated());
    }

    @Test
    void bug01_postArtistVenueConcert_return201() throws Exception {
        mockMvc.perform(post("/api/artists").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "name": "Racoon", "genre": "Pop", "bio": "Dutch band from Zeeland." }
                                """))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/venues").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "name": "TivoliVredenburg", "city": "Utrecht", "capacity": 2000 }
                                """))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/concerts").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "New Year Special",
                                  "date": "2099-01-01",
                                  "artist": { "id": 1 },
                                  "venue": { "id": 1 },
                                  "totalSeats": 100,
                                  "availableSeats": 100,
                                  "ticketPrice": 50.00
                                }
                                """))
                .andExpect(status().isCreated());
    }

    // ---------- BUG-02: available seats are decremented ----------

    @Test
    void bug02_createBooking_decrementsAvailableSeats() throws Exception {
        mockMvc.perform(get("/api/concerts/3"))
                .andExpect(jsonPath("$.availableSeats").value(5994));

        mockMvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON).content(BOOKING_CONCERT_3))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/concerts/3"))
                .andExpect(jsonPath("$.availableSeats").value(5992));  // 5994 - 2
    }

    // ---------- BUG-03: DELETE returns 204 No Content ----------

    @Test
    void bug03_deleteBooking_returns204WithEmptyBody() throws Exception {
        mockMvc.perform(delete("/api/bookings/1"))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
    }

    @Test
    void bug03_deleteArtistVenueConcert_return204() throws Exception {
        // Concert 6 has no bookings, so it can be deleted without breaking a foreign key
        mockMvc.perform(delete("/api/concerts/6")).andExpect(status().isNoContent());

        // Seeded artists and venues are referenced by concerts, so create fresh ones to delete
        String artist = mockMvc.perform(post("/api/artists").contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"name\": \"Temp\", \"genre\": \"Jazz\", \"bio\": \"-\" }"))
                .andReturn().getResponse().getContentAsString();
        Long artistId = com.jayway.jsonpath.JsonPath.parse(artist).read("$.id", Long.class);
        mockMvc.perform(delete("/api/artists/{id}", artistId)).andExpect(status().isNoContent());

        String venue = mockMvc.perform(post("/api/venues").contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"name\": \"Temp\", \"city\": \"Utrecht\", \"capacity\": 10 }"))
                .andReturn().getResponse().getContentAsString();
        Long venueId = com.jayway.jsonpath.JsonPath.parse(venue).read("$.id", Long.class);
        mockMvc.perform(delete("/api/venues/{id}", venueId)).andExpect(status().isNoContent());
    }

    @Test
    void bug03_deleteUnknownId_stillReturns404() throws Exception {
        mockMvc.perform(delete("/api/bookings/9999")).andExpect(status().isNotFound());
    }

    // ---------- BUG-04: total price is computed ----------

    @Test
    void bug04_totalPrice_isTicketPriceTimesNumberOfTickets() throws Exception {
        // Concert 3 has a ticket price of 65.00 -> 3 x 65.00 = 195.00
        mockMvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "customerName": "Test Student",
                                  "customerEmail": "test@example.com",
                                  "concert": { "id": 3 },
                                  "numberOfTickets": 3
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalPrice").value(195.00));
    }

    // ---------- BUG-05: bookings are filtered by concert ----------

    @Test
    void bug05_bookingsByConcert_returnsOnlyThatConcert() throws Exception {
        mockMvc.perform(get("/api/bookings/concert/3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[*].concert.id", everyItem(is(3))));

        mockMvc.perform(get("/api/bookings/concert/4"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].customerName").value("Emma Jansen"));
    }
}
