package hai704i.hotel.serveur.domaine;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Un séjour : des dates CIVILES (pas des instants) et un nombre de personnes. */
public record Sejour(LocalDate arrivee, LocalDate depart, int personnes) {

    /** Nombre de nuits : la nuit du départ n'est pas comptée. */
    public int nuits() {
        return (int) ChronoUnit.DAYS.between(arrivee, depart);
    }
}
