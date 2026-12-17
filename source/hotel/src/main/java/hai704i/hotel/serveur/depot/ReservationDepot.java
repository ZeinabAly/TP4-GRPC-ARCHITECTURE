package hai704i.hotel.serveur.depot;

import hai704i.hotel.serveur.domaine.Reservation;
import java.time.LocalDate;
import java.util.Optional;

/**
   La frontière de persistance : ce dont le service a besoin, exprimé avec les types du métier.
   La réalisation (ici JPA/H2) peut changer sans que le service ni la couche gRPC ne changent.
 */
public interface ReservationDepot {

    /** La réservation déjà faite par cette agence avec cette clé d'idempotence, s'il y en a une. */
    Optional<Reservation> parCle(String agenceId, String cle);
    
    boolean chevauche(String chambreId, LocalDate arrivee, LocalDate depart);

    Reservation enregistrer(Reservation reservation);

    long compter();
}
