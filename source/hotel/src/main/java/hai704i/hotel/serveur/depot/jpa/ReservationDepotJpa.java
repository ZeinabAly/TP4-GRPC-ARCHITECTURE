package hai704i.hotel.serveur.depot.jpa;

import hai704i.hotel.serveur.depot.ReservationDepot;
import hai704i.hotel.serveur.domaine.Reservation;
import hai704i.hotel.serveur.domaine.Sejour;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;


@Repository
@Transactional
public class ReservationDepotJpa implements ReservationDepot {

    private final ReservationJpa jpa;

    ReservationDepotJpa(ReservationJpa jpa) {
        this.jpa = jpa;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Reservation> parCle(String agenceId, String cle) {
        return jpa.findByCleRejeu(ReservationEntite.cleRejeu(agenceId, cle)).map(ReservationDepotJpa::versMetier);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean chevauche(String chambreId, LocalDate arrivee, LocalDate depart) {
        return jpa.existsByChambreIdAndArriveeLessThanAndDepartGreaterThan(chambreId, depart, arrivee);
    }

    @Override
    public Reservation enregistrer(Reservation r) {
        ReservationEntite ligne = new ReservationEntite(r.reference(), r.chambreId(), r.sejour().arrivee(),
                r.sejour().depart(), r.sejour().personnes(), r.agenceId(), r.nom(), r.prenom(),
                r.prixSejourCentimes(), r.cle());
        return versMetier(jpa.save(ligne));
    }

    @Override
    @Transactional(readOnly = true)
    public long compter() {
        return jpa.count();
    }

    private static Reservation versMetier(ReservationEntite l) {
        return new Reservation(l.getCodeReference(), l.getChambreId(),
                new Sejour(l.getArrivee(), l.getDepart(), l.getPersonnes()), l.getAgenceId(),
                l.getNom(), l.getPrenom(), l.getPrixSejourCentimes(), l.getCleIdempotence());
    }
}
