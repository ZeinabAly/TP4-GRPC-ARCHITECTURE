package hai704i.hotel.serveur.depot.jpa;

import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Le dépôt Spring Data : Spring en écrit la réalisation à partir des NOMS de méthodes.
 * Interne au paquetage jpa.
 */
interface ReservationJpa extends JpaRepository<ReservationEntite, Long> {

    Optional<ReservationEntite> findByCleRejeu(String cleRejeu);

    /**
     * Chevauchement : une réservation de cette chambre qui ARRIVE avant {@code depart} et PART
     * après {@code arrivee}. Les paramètres suivent l'ordre des conditions du nom.
     */
    boolean existsByChambreIdAndArriveeLessThanAndDepartGreaterThan(String chambreId, LocalDate depart,
                                                                    LocalDate arrivee);
}
