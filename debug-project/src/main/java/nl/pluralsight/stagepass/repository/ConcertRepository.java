package nl.pluralsight.stagepass.repository;

import nl.pluralsight.stagepass.model.Concert;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface ConcertRepository extends JpaRepository<Concert, Long> {

    // FEAT-02: Spring Data derives the query from the method name: WHERE artist.id = ?
    List<Concert> findByArtistId(Long artistId);

    // FEAT-03: WHERE date > ? ORDER BY date ASC
    List<Concert> findByDateAfterOrderByDateAsc(LocalDate date);
}
