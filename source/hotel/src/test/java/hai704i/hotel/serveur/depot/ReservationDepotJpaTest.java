package hai704i.hotel.serveur.depot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hai704i.hotel.serveur.depot.jpa.ReservationDepotJpa;
import hai704i.hotel.serveur.domaine.Reservation;
import hai704i.hotel.serveur.domaine.Sejour;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

/**
 * La réalisation JPA, sur une base H2 en mémoire propre à ce test : ce qui est écrit se relit
 * avec les mêmes valeurs, la clé de rejeu est retrouvée, et le chevauchement est bien calculé.
 */
@DataJpaTest
@Import(ReservationDepotJpa.class)
class ReservationDepotJpaTest {

    @Autowired
    private ReservationDepot depot;

    private static Reservation reservation(String chambre, String arrivee, String depart, String cle) {
        return new Reservation("TST-" + cle, chambre,
                new Sejour(LocalDate.parse(arrivee), LocalDate.parse(depart), 2),
                "agence-soleil", "Dupont", "Marie", 27_000, cle);
    }

    @Test
    void ecrireEtRelireParLaCleDeRejeu() {
        Reservation r = reservation("T-2", "2026-12-20", "2026-12-23", "cle-1");
        depot.enregistrer(r);
        assertEquals(r, depot.parCle("agence-soleil", "cle-1").orElseThrow());
        assertTrue(depot.parCle("agence-horizon", "cle-1").isEmpty());   // la clé est PAR agence
        assertTrue(depot.parCle("agence-soleil", "autre").isEmpty());
        assertEquals(1, depot.compter());
    }

    @Test
    void leChevauchementSeCalculeSurLesNuits() {
        depot.enregistrer(reservation("T-2", "2026-12-20", "2026-12-23", "cle-1"));
        LocalDate d = LocalDate.parse("2026-12-20");
        assertTrue(depot.chevauche("T-2", d.plusDays(2), d.plusDays(5)));      // arrive le 22
        assertTrue(depot.chevauche("T-2", d.minusDays(2), d.plusDays(1)));     // part le 21
        assertTrue(depot.chevauche("T-2", d, d.plusDays(3)));                  // mêmes nuits
        assertTrue(depot.chevauche("T-2", d.plusDays(1), d.plusDays(2)));      // à l'intérieur
        assertTrue(depot.chevauche("T-2", d.minusDays(1), d.plusDays(4)));     // autour
        assertFalse(depot.chevauche("T-2", d.plusDays(3), d.plusDays(5)));     // arrive le jour du départ
        assertFalse(depot.chevauche("T-2", d.minusDays(3), d));                // part le jour de l'arrivée
        assertFalse(depot.chevauche("T-3", d, d.plusDays(3)));                 // une autre chambre
    }
}
