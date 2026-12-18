package nl.pluralsight.stagepass.controller;

import jakarta.validation.Valid;
import nl.pluralsight.stagepass.dto.ConcertSummary;
import nl.pluralsight.stagepass.model.Concert;
import nl.pluralsight.stagepass.service.BookingService;
import nl.pluralsight.stagepass.service.ConcertService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/concerts")
public class ConcertController {

    private final ConcertService concertService;
    private final BookingService bookingService;

    public ConcertController(ConcertService concertService, BookingService bookingService) {
        this.concertService = concertService;
        this.bookingService = bookingService;
    }

    @GetMapping
    public ResponseEntity<List<Concert>> getAllConcerts() {
        return ResponseEntity.ok(concertService.getAllConcerts());
    }

    @GetMapping("/{id}")
    public ResponseEntity<Concert> getConcertById(@PathVariable Long id) {
        return concertService.getConcertById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    public ResponseEntity<Concert> createConcert(@Valid @RequestBody Concert concert) {
        Concert created = concertService.createConcert(concert);
        // BUG-01: a successfully created resource returns 201 Created, not 200 OK
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{id}")
    public ResponseEntity<Concert> updateConcert(@PathVariable Long id, @Valid @RequestBody Concert concert) {
        return concertService.updateConcert(id, concert)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteConcert(@PathVariable Long id) {
        if (concertService.deleteConcert(id)) {
            // BUG-03: a successful delete without a response body returns 204 No Content
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.notFound().build();
    }

    // FEAT-04: GET /api/concerts/{id}/summary -> 404 when the concert does not exist
    @GetMapping("/{id}/summary")
    public ResponseEntity<ConcertSummary> getConcertSummary(@PathVariable Long id) {
        return bookingService.getConcertSummary(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    // FEAT-03: GET /api/concerts/upcoming
    // No conflict with /{id}: Spring prefers the literal path "upcoming" over the {id} variable.
    @GetMapping("/upcoming")
    public ResponseEntity<List<Concert>> getUpcomingConcerts() {
        return ResponseEntity.ok(concertService.getUpcomingConcerts());
    }

    // FEAT-02: GET /api/concerts/artist/{artistId}
    @GetMapping("/artist/{artistId}")
    public ResponseEntity<List<Concert>> getConcertsByArtist(@PathVariable Long artistId) {
        return ResponseEntity.ok(concertService.getConcertsByArtist(artistId));
    }
}
