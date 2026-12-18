# Workshop 8w – StagePass: Uitwerkingen

Solutions for *Workbook 8w – Workshop – StagePass (v7.2 Y)*: all 5 bug tickets (required) and all 5 feature requests (bonus).

**How to read the history:**
- The first commit is the original `debug-project`.
- After that, **every ticket has its own commit**.
- Run `git log --oneline` to see the list, and `git show <commit>` to see exactly what changed for one ticket. In IntelliJ: *Git → Log*.
- Every change in the code is marked with a comment (`// BUG-02: ...`, `// FEAT-04: ...`).

```
e78f5d8 Add acceptance tests for all bug tickets and feature requests (H2)
ea4ea72 FEAT-05: Bean Validation on Booking and Concert, 400 with field errors
847e9c3 FEAT-04: GET /api/concerts/{id}/summary with seats booked and revenue
396b407 FEAT-03: GET /api/concerts/upcoming, sorted by date ascending
b463f62 FEAT-02: GET /api/concerts/artist/{artistId}
6bd6a46 FEAT-01: reject bookings with more tickets than available seats (409 Conflict)
f86f9d2 BUG-05: filter bookings by concert with findByConcertId
affe482 BUG-04: compute totalPrice as ticketPrice x numberOfTickets with BigDecimal
b5b5816 BUG-02: decrement the concert's available seats when a booking is created
423a73b BUG-03: return 204 No Content from all DELETE endpoints
5a35e31 BUG-01: return 201 Created from all POST endpoints
9821ccf Start: original StagePass debug project (Workshop 8w)
```

## Running

**The app (MySQL):**
1. In MySQL Workbench, run `CREATE SCHEMA stagepass;`.
2. Put your own username and password in `src/main/resources/application.properties`.
3. Run `StagepassApplication`. The API starts on http://localhost:8080.

`ddl-auto=create` together with `data.sql` rebuilds the database and seed data on **every** start. Data you deleted comes back after a restart.

**The tests (no MySQL needed, they use an in-memory H2 database):**
```bash
./mvnw test        # Windows: mvnw.cmd test
```
- `BugTicketsTest`: acceptance criteria of BUG-01 to BUG-05.
- `FeatureRequestsTest`: acceptance criteria of FEAT-01 to FEAT-05.
- Each test runs in a transaction that is rolled back, so every test starts with the same seed data.
- On the original code, 17 of the 20 tests fail; after the fixes, all 20 pass.

---

## Part 1 – Bug tickets

| Ticket | Layer | Cause | Fix |
|---|---|---|---|
| **BUG-01** Wrong status on create | Controller | All 4 `@PostMapping` methods returned `ResponseEntity.ok(created)` (200) | `ResponseEntity.status(HttpStatus.CREATED).body(created)` (**201 Created**) in `ArtistController`, `VenueController`, `ConcertController` and `BookingController` |
| **BUG-02** Seats not decremented | Service | `BookingService.createBooking` saved the booking but never changed the concert | `concert.setAvailableSeats(concert.getAvailableSeats() - booking.getNumberOfTickets()); concertRepository.save(concert);` |
| **BUG-03** Delete returns wrong status | Controller | All 4 `@DeleteMapping` methods returned `ResponseEntity.ok().build()` (200) | `ResponseEntity.noContent().build()` (**204 No Content**, empty body). A delete for an unknown ID still returns 404. |
| **BUG-04** Total price always 0 | Service | `booking.setTotalPrice(BigDecimal.ZERO)` | `concert.getTicketPrice().multiply(BigDecimal.valueOf(booking.getNumberOfTickets()))` |
| **BUG-05** Concert filter returns all bookings | Service | `getBookingsByConcert` called `bookingRepository.findAll()` and ignored `concertId` | `bookingRepository.findByConcertId(concertId)`. The method already existed in the repository. |

### Checks
- **BUG-01:** `POST /api/bookings` with the example body returns **201**.
- **BUG-02:** `GET /api/concerts/3` shows `availableSeats` 5994. After a booking of 2 tickets it shows **5992**.
- **BUG-03:** `DELETE /api/bookings/1` returns **204** with no body.
- **BUG-04:** 3 tickets for concert 3 (€65.00) gives `totalPrice` **195.00**.
- **BUG-05:**
  - `/api/bookings/concert/3` returns 2 bookings (Jan de Vries, Sophie Bakker).
  - `/api/bookings/concert/4` returns 1 booking (Emma Jansen).
  - Before the fix, both returned all 3.

### Notes
- **Why `BigDecimal` and not `double`?** `0.1 + 0.2` in `double` gives `0.30000000000000004`. For money you want exact decimals, so use `BigDecimal` and its `multiply`/`add` methods. `*` and `+` don't work on `BigDecimal`.
- **BUG-03 "add your deleted data back":**
  - Restarting the app is enough, because `ddl-auto=create` and `data.sql` reload everything.
  - Deleting a seeded **artist** or **venue** gives a **500**: concerts still point to it (foreign key). The same goes for a concert that has bookings.
  - To test those deletes, delete a resource you just created, or concert 6, which has no bookings.
- **BUG-02 + cancelling:** `DELETE /api/bookings/{id}` does **not** give the seats back. The workshop doesn't ask for it, but it's a good discussion point: should cancelling restore the seats?
- **BUG-02 and concurrency:** two simultaneous bookings can both read the same number of seats. A real system needs locking (for example `@Version` / optimistic locking). That's outside the scope of this workshop.

---

## Part 2 – Feature requests (bonus)

### FEAT-01 – Overbooking protection
- **Already in the project:** `InsufficientSeatsException` and a `GlobalExceptionHandler` (`@RestControllerAdvice`) that returns **409 Conflict** with `{"message": ...}`.
- **Was missing:** the check in `BookingService.createBooking()`:
  ```java
  if (concert.getAvailableSeats() < booking.getNumberOfTickets()) {
      throw new InsufficientSeatsException("Not enough seats available for '...': requested 6, available 5");
  }
  ```
- **Order matters:** the check happens *before* the seats are decremented and before anything is saved. A rejected booking doesn't change anything.
- **Testing:**
  - Concert 4 has 15 seats left. Book 10, then 6: you get **409**.
  - Concert 5 has exactly 10 seats left. Booking exactly 10 **succeeds**.
  - Booking 11 tickets gives a 400 after FEAT-05 (`@Max(10)`), before the seat check is even reached.

### FEAT-02 – Concerts by artist
| Layer | Code |
|---|---|
| Repository | `List<Concert> findByArtistId(Long artistId);` Spring Data derives the query from the method name (`artist.id = ?`). |
| Service | `getConcertsByArtist(Long artistId)` |
| Controller | `@GetMapping("/artist/{artistId}")` |

- `/api/concerts/artist/1` returns the 2 Rolling Stones concerts.
- `/api/concerts/artist/999` returns `[]` with **200**: an empty list isn't an error.

### FEAT-03 – Upcoming concerts
| Layer | Code |
|---|---|
| Repository | `List<Concert> findByDateAfterOrderByDateAsc(LocalDate date);` (`date > ? ORDER BY date ASC`) |
| Service | `getUpcomingConcerts()` calls the repository method with `LocalDate.now()` |
| Controller | `@GetMapping("/upcoming")` |

- **Before** this feature, `GET /api/concerts/upcoming` returned **400**. Spring treated `upcoming` as the `{id}` of `/{id}` and couldn't convert it to a `Long`.
- **After** it, the literal path `/upcoming` takes priority over the `{id}` variable.
- **Note:** `After` means *strictly after* today, so a concert that takes place today is not "upcoming". If you want to include today, use `findByDateGreaterThanEqualOrderByDateAsc`.

### FEAT-04 – Concert booking summary
- **`dto/ConcertSummary`:** a Java `record` with `concertId`, `concertTitle`, `totalSeats`, `seatsBooked`, `availableSeats`, `totalRevenue`.
- **`BookingService.getConcertSummary(id)`:**
  - `seatsBooked` = the sum of `numberOfTickets` (`mapToInt(...).sum()`).
  - `totalRevenue` = the sum of `totalPrice` (`map(...).reduce(BigDecimal.ZERO, BigDecimal::add)`).
- **Controller:** `@GetMapping("/{id}/summary")`, which returns **404** for an unknown concert. The service returns an `Optional`, just like `getConcertById`.
- **`GET /api/concerts/3/summary`:**
  ```json
  { "concertId": 3, "concertTitle": "Tiësto Summer Bash", "totalSeats": 6000,
    "seatsBooked": 6, "availableSeats": 5994, "totalRevenue": 390.00 }
  ```
  6 + 5994 = 6000 ✔
- **Caveat about the seed data:** for **concerts 4 and 5**, `seatsBooked + availableSeats ≠ totalSeats`. The seed data sets their `available_seats` low on purpose, to test overbooking, but there are no bookings that account for those seats (concert 4: 3 booked + 15 available, out of 6000). The calculation is correct. It's the seed data that isn't consistent. For concert 3, and for every concert that only gets bookings through the API, the numbers add up.

### FEAT-05 – Input validation
- **`Booking`:**
  - `customerName`: `@NotBlank`
  - `customerEmail`: `@NotBlank @Email`
  - `numberOfTickets`: `@Min(1) @Max(10)`
- **`Concert`:**
  - `title`: `@NotBlank`
  - `date`: `@NotNull @FutureOrPresent`
  - `totalSeats`: `@Positive`
  - `ticketPrice`: `@NotNull @DecimalMin("0.01")`
- **`@Valid`** on the `@RequestBody` of `POST /api/bookings`, `POST /api/concerts` and `PUT /api/concerts/{id}`. Without `@Valid`, the annotations are ignored at the controller.
- **Extra:** `GlobalExceptionHandler` handles `MethodArgumentNotValidException`. Spring already returns 400 without it, but this way the response says **which field** is wrong:
  ```json
  { "message": "Validation failed", "errors": { "customerEmail": "must be a well-formed email address" } }
  ```

**Known side effect (a good discussion point):**
- After FEAT-05, booking a **past** concert (concert 1 or 2) gives a **500**.
- Why: BUG-02 saves the concert again, and JPA/Hibernate runs Bean Validation on every save, not only at `@Valid`. A past date then fails `@FutureOrPresent` (`ConstraintViolationException`).
- The tickets don't ask for a fix. A neat solution would be to refuse bookings for past concerts in `createBooking` with a clear 400 or 409, before anything is saved.

---

## Project structure

```
nl.pluralsight.stagepass
├── StagepassApplication
├── controller   ArtistController, VenueController, ConcertController, BookingController
├── service      ArtistService, VenueService, ConcertService, BookingService
├── repository   ArtistRepository, VenueRepository, ConcertRepository, BookingRepository
├── model        Artist, Venue, Concert, Booking
├── dto          ConcertSummary (FEAT-04)
└── exception    InsufficientSeatsException, GlobalExceptionHandler
```

## Differences from the original project (besides the tickets)
- **Test dependency:** `h2` in `pom.xml` (test scope) and `src/test/resources/application.properties`, so the tests run without MySQL.
- **Maven wrapper** (`mvnw`) and **`.gitignore`** added.
