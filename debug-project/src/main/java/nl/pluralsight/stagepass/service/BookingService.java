package nl.pluralsight.stagepass.service;

import nl.pluralsight.stagepass.dto.ConcertSummary;
import nl.pluralsight.stagepass.exception.InsufficientSeatsException;
import nl.pluralsight.stagepass.model.Booking;
import nl.pluralsight.stagepass.model.Concert;
import nl.pluralsight.stagepass.repository.BookingRepository;
import nl.pluralsight.stagepass.repository.ConcertRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Service
public class BookingService {

    private final BookingRepository bookingRepository;
    private final ConcertRepository concertRepository;

    public BookingService(BookingRepository bookingRepository, ConcertRepository concertRepository) {
        this.bookingRepository = bookingRepository;
        this.concertRepository = concertRepository;
    }

    public List<Booking> getAllBookings() {
        return bookingRepository.findAll();
    }

    public Optional<Booking> getBookingById(Long id) {
        return bookingRepository.findById(id);
    }

    public List<Booking> getBookingsByConcert(Long concertId) {
        // BUG-05: use the repository's filter method instead of findAll()
        return bookingRepository.findByConcertId(concertId);
    }

    @Transactional
    public Booking createBooking(Booking booking) {
        Concert concert = concertRepository.findById(booking.getConcert().getId())
                .orElseThrow(() -> new RuntimeException("Concert not found"));

        // FEAT-01: overbooking protection -> GlobalExceptionHandler turns this into 409 Conflict
        if (concert.getAvailableSeats() < booking.getNumberOfTickets()) {
            throw new InsufficientSeatsException("Not enough seats available for '" + concert.getTitle()
                    + "': requested " + booking.getNumberOfTickets()
                    + ", available " + concert.getAvailableSeats());
        }

        // BUG-04: total price = ticket price x number of tickets (BigDecimal, no double rounding issues)
        BigDecimal totalPrice = concert.getTicketPrice()
                .multiply(BigDecimal.valueOf(booking.getNumberOfTickets()));
        booking.setTotalPrice(totalPrice);

        // Set booking date and concert reference
        booking.setBookingDate(LocalDate.now());
        booking.setConcert(concert);

        // BUG-02: the booked tickets are no longer available for this concert
        concert.setAvailableSeats(concert.getAvailableSeats() - booking.getNumberOfTickets());
        concertRepository.save(concert);

        return bookingRepository.save(booking);
    }

    public boolean cancelBooking(Long id) {
        if (bookingRepository.existsById(id)) {
            bookingRepository.deleteById(id);
            return true;
        }
        return false;
    }

    // FEAT-04: summary of seats sold and revenue; empty Optional -> 404 in the controller
    public Optional<ConcertSummary> getConcertSummary(Long concertId) {
        return concertRepository.findById(concertId).map(concert -> {
            List<Booking> bookings = bookingRepository.findByConcertId(concertId);

            int seatsBooked = bookings.stream()
                    .mapToInt(Booking::getNumberOfTickets)
                    .sum();

            BigDecimal totalRevenue = bookings.stream()
                    .map(Booking::getTotalPrice)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            return new ConcertSummary(
                    concert.getId(),
                    concert.getTitle(),
                    concert.getTotalSeats(),
                    seatsBooked,
                    concert.getAvailableSeats(),
                    totalRevenue);
        });
    }
}
