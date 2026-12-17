package hai704i.hotel.serveur.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hai704i.hotel.serveur.domaine.Identite;
import hai704i.hotel.serveur.domaine.Offre;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Le MÉTIER de l'hôtel, sans réseau ni base : tarifs partenaires, identité, chevauchement,
 * rejeu. Un dépôt en mémoire et une horloge figée au 1er décembre 2026.
 */
class ServiceHotelTest {

    static final Identite SOLEIL = new Identite("agence-soleil", "secret-soleil");
    static final Identite HORIZON = new Identite("agence-horizon", "secret-horizon");
    static final Identite VITRINE = new Identite("agence-vitrine", "secret-vitrine");

    DepotMemoire depot;
    ServiceHotel service;

    @BeforeEach
    void preparer() {
        depot = new DepotMemoire();
        service = fabriquer(depot);
    }

    static ServiceHotel fabriquer(DepotMemoire depot) {
        return JeuDEssai.serviceHotel(depot);
    }

    static void assertRefus(RefusMetier.Nature attendue, Runnable appel) {
        RefusMetier e = assertThrows(RefusMetier.class, appel::run);
        assertEquals(attendue, e.nature(), e.getMessage());
    }

    Offre offreDouble(Identite agence) {
        return service.rechercher(agence, "2026-12-20", "2026-12-23", 2, null).offres().stream()
                .filter(o -> o.chambre().id().equals("T-2")).findFirst().orElseThrow();
    }

    // ------------------------------------------------------------ A2 : rechercher, consulter

    @Test
    void uneRechercheRendLesOffresTrieesParPrixAvecLesInfosDeLHotel() {
        var res = service.rechercher(SOLEIL, "2026-12-20", "2026-12-23", 1, null);
        assertEquals("Hotel Test", res.hotel().nom());
        assertEquals(3, res.offres().size());
        assertEquals(List.of("T-1", "T-2", "T-3"), res.offres().stream().map(o -> o.chambre().id()).toList());
    }

    @Test
    void uneRechercheSansResultatSeTermineNormalementAvecUneListeVide() {
        var res = service.rechercher(SOLEIL, "2026-12-20", "2026-12-23", 6, null);   // aucune chambre à 6 lits
        assertTrue(res.offres().isEmpty());
    }

    @Test
    void lePlafondDePrixFiltreEtSonAbsenceNeFiltrePas() {
        // soleil : T-1 = 7 200 / nuit, 3 nuits = 21 600 ; T-2 = 27 000 ; T-3 = 54 000
        assertEquals(1, service.rechercher(SOLEIL, "2026-12-20", "2026-12-23", 1, 21_600L).offres().size());
        assertEquals(3, service.rechercher(SOLEIL, "2026-12-20", "2026-12-23", 1, null).offres().size());
        assertRefus(RefusMetier.Nature.DEMANDE_INVALIDE,
                () -> service.rechercher(SOLEIL, "2026-12-20", "2026-12-23", 1, 0L));   // 0 n'est pas « absent »
    }

    @Test
    void consulterRendLeDetailOuIntrouvable() {
        Offre o = offreDouble(SOLEIL);
        assertEquals(o, service.consulter(SOLEIL, o.id()).offre());
        assertRefus(RefusMetier.Nature.INTROUVABLE,
                () -> service.consulter(SOLEIL, "T-99/2026-12-20/2026-12-23/2"));
        assertRefus(RefusMetier.Nature.INTROUVABLE,
                () -> service.consulter(SOLEIL, "T-1/2026-12-20/2026-12-23/2"));   // 1 lit, 2 personnes
        assertRefus(RefusMetier.Nature.DEMANDE_INVALIDE, () -> service.consulter(SOLEIL, "n'importe quoi"));
    }

    @Test
    void laPhotoArriveAvecSonTypeOuIntrouvable() {
        Offre double_ = offreDouble(SOLEIL);
        assertEquals("image/jpeg", service.photo(SOLEIL, double_.id()).typeMedia());
        assertEquals(3, service.photo(SOLEIL, double_.id()).contenu().length);
        assertRefus(RefusMetier.Nature.INTROUVABLE, () -> service.photo(SOLEIL, "T-1/2026-12-20/2026-12-23/1"));
    }

    // ------------------------------------------------------------ A3 : identité, tarif

    @Test
    void deuxAgencesVoientDeuxPrixPourLaMemeChambre() {
        Offre pourSoleil = offreDouble(SOLEIL);
        Offre pourHorizon = offreDouble(HORIZON);
        assertEquals(pourSoleil.id(), pourHorizon.id());               // la même chambre, le même séjour...
        assertEquals(9_000, pourSoleil.prixNuitCentimes());            // ...90 % de 100,00 EUR
        assertEquals(10_500, pourHorizon.prixNuitCentimes());          // ...105 %
        assertEquals(27_000, pourSoleil.prixSejourCentimes());
        assertEquals(31_500, pourHorizon.prixSejourCentimes());
    }

    @Test
    void uneAgenceAbsenteOuInconnueOuAuSecretFauxEstNonAuthentifiee() {
        assertRefus(RefusMetier.Nature.NON_AUTHENTIFIE,
                () -> service.rechercher(new Identite("", ""), "2026-12-20", "2026-12-23", 1, null));
        assertRefus(RefusMetier.Nature.NON_AUTHENTIFIE,
                () -> service.rechercher(null, "2026-12-20", "2026-12-23", 1, null));
        assertRefus(RefusMetier.Nature.NON_AUTHENTIFIE,
                () -> service.rechercher(new Identite("agence-inconnue", "x"), "2026-12-20", "2026-12-23", 1, null));
        assertRefus(RefusMetier.Nature.NON_AUTHENTIFIE,
                () -> service.rechercher(new Identite("agence-soleil", "FAUX"), "2026-12-20", "2026-12-23", 1, null));
    }

    @Test
    void lIdentiteEstVerifieeAvantLaDemande() {
        // dates absurdes ET identité fausse : c'est l'identité qui est refusée, pas les dates
        assertRefus(RefusMetier.Nature.NON_AUTHENTIFIE,
                () -> service.rechercher(new Identite("agence-soleil", "FAUX"), "n'importe quoi", "", -5, null));
    }

    @Test
    void uneAgenceConnueMaisNonAutoriseeAUnAutreStatutQueLInconnue() {
        Offre o = offreDouble(VITRINE);                                    // la vitrine peut chercher
        assertRefus(RefusMetier.Nature.NON_AUTORISE,
                () -> service.reserver(VITRINE, "cle-v", o.id(), "Dupont", "Marie"));
        assertEquals(0, depot.compter());
    }

    // ------------------------------------------------------------ A3 : réserver, rejouer

    @Test
    void reserverRendUneReferenceEtLeChevauchementEstRefuse() {
        Offre o = offreDouble(SOLEIL);
        var c = service.reserver(SOLEIL, "cle-1", o.id(), "Dupont", "Marie");
        assertFalse(c.rejeu());
        assertTrue(c.reservation().reference().startsWith("TST-"));
        assertEquals(27_000, c.reservation().prixSejourCentimes());

        // une autre agence, une autre clé, mêmes nuits : la chambre est prise
        assertRefus(RefusMetier.Nature.CHAMBRE_PRISE,
                () -> service.reserver(HORIZON, "cle-2", o.id(), "Martin", "Paul"));
        // chevauchement partiel : arrive le 22, la chambre est prise jusqu'au 23
        assertRefus(RefusMetier.Nature.CHAMBRE_PRISE,
                () -> service.reserver(HORIZON, "cle-3", "T-2/2026-12-22/2026-12-25/2", "Martin", "Paul"));
        // arrive le jour du départ (le 23) : possible
        assertEquals(1, depot.compter());
        service.reserver(HORIZON, "cle-4", "T-2/2026-12-23/2026-12-25/2", "Martin", "Paul");
        assertEquals(2, depot.compter());
    }

    @Test
    void rejouerLaMemeDemandeRendLaMemeReservationSansDoublon() {
        Offre o = offreDouble(SOLEIL);
        var premiere = service.reserver(SOLEIL, "cle-rejeu", o.id(), "Dupont", "Marie");
        var seconde = service.reserver(SOLEIL, "cle-rejeu", o.id(), "Dupont", "Marie");
        assertFalse(premiere.rejeu());
        assertTrue(seconde.rejeu());
        assertEquals(premiere.reservation().reference(), seconde.reservation().reference());
        assertEquals(1, depot.compter());                                    // UNE seule réservation
    }

    @Test
    void laMemeCleAvecUneAutreDemandeEstRefusee() {
        Offre o = offreDouble(SOLEIL);
        service.reserver(SOLEIL, "cle-x", o.id(), "Dupont", "Marie");
        assertRefus(RefusMetier.Nature.CLE_REUTILISEE,
                () -> service.reserver(SOLEIL, "cle-x", "T-3/2026-12-20/2026-12-23/2", "Dupont", "Marie"));
        assertRefus(RefusMetier.Nature.CLE_REUTILISEE,
                () -> service.reserver(SOLEIL, "cle-x", o.id(), "Autre", "Personne"));
        assertEquals(1, depot.compter());
    }

    @Test
    void uneCleDUneAutreAgenceNeSertPasDeRejeu() {
        Offre o = offreDouble(SOLEIL);
        service.reserver(SOLEIL, "cle-commune", o.id(), "Dupont", "Marie");
        assertRefus(RefusMetier.Nature.CHAMBRE_PRISE,
                () -> service.reserver(HORIZON, "cle-commune", o.id(), "Dupont", "Marie"));
    }

    @Test
    void uneDemandeMalFormeeEstRefuseeAvecUnStatutDeDemande() {
        Offre o = offreDouble(SOLEIL);
        assertRefus(RefusMetier.Nature.DEMANDE_INVALIDE, () -> service.reserver(SOLEIL, "", o.id(), "D", "M"));
        assertRefus(RefusMetier.Nature.DEMANDE_INVALIDE, () -> service.reserver(SOLEIL, "c", o.id(), " ", "M"));
        assertRefus(RefusMetier.Nature.DEMANDE_INVALIDE,
                () -> service.reserver(SOLEIL, "c", "T-2/2026-12-23/2026-12-20/2", "D", "M"));   // départ avant arrivée
        assertRefus(RefusMetier.Nature.DEMANDE_INVALIDE,
                () -> service.reserver(SOLEIL, "c", "T-2/2026-12-20/2026-12-23/0", "D", "M"));   // 0 personne
        assertRefus(RefusMetier.Nature.DEMANDE_INVALIDE,
                () -> service.reserver(SOLEIL, "c", "T-2/2026-11-20/2026-11-23/2", "D", "M"));   // dans le passé
        assertRefus(RefusMetier.Nature.INTROUVABLE,
                () -> service.reserver(SOLEIL, "c", "T-42/2026-12-20/2026-12-23/2", "D", "M"));  // chambre inexistante
        assertEquals(0, depot.compter());
    }

    @Test
    void lesDatesIncoherentesDeLaRechercheSontRefusees() {
        assertRefus(RefusMetier.Nature.DEMANDE_INVALIDE,
                () -> service.rechercher(SOLEIL, "2026-12-23", "2026-12-20", 1, null));
        assertRefus(RefusMetier.Nature.DEMANDE_INVALIDE,
                () -> service.rechercher(SOLEIL, "2026-12-20", "2026-12-20", 1, null));
        assertRefus(RefusMetier.Nature.DEMANDE_INVALIDE,
                () -> service.rechercher(SOLEIL, "20/12/2026", "23/12/2026", 1, null));
        assertRefus(RefusMetier.Nature.DEMANDE_INVALIDE,
                () -> service.rechercher(SOLEIL, "2026-12-20", "2026-12-23", 0, null));
        assertRefus(RefusMetier.Nature.DEMANDE_INVALIDE,
                () -> service.rechercher(SOLEIL, "2026-12-20", "2027-12-23", 1, null));   // plus de 60 nuits
    }

    @Test
    void uneChambreReserveeDisparaitDesOffresEtNEstPlusConsultable() {
        Offre o = offreDouble(SOLEIL);
        service.reserver(SOLEIL, "cle-1", o.id(), "Dupont", "Marie");
        var offres = service.rechercher(HORIZON, "2026-12-20", "2026-12-23", 2, null).offres();
        assertEquals(List.of("T-3"), offres.stream().map(x -> x.chambre().id()).toList());
        assertRefus(RefusMetier.Nature.INTROUVABLE, () -> service.consulter(HORIZON, o.id()));
    }

    @Test
    void deuxReservationsSimultaneesDeLaMemeChambreNEnDonnentQuUne() throws Exception {
        // la pause dans le dépôt élargit la fenêtre entre « libre ? » et « enregistrer »
        DepotMemoire lent = new DepotMemoire(50);
        ServiceHotel s = fabriquer(lent);
        CountDownLatch depart = new CountDownLatch(1);
        AtomicInteger reussies = new AtomicInteger();
        AtomicInteger refusees = new AtomicInteger();
        List<Thread> fils = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            final int n = i;
            Thread t = new Thread(() -> {
                try {
                    depart.await();
                    s.reserver(n % 2 == 0 ? SOLEIL : HORIZON, "cle-" + n, "T-2/2026-12-20/2026-12-23/2", "N" + n, "P");
                    reussies.incrementAndGet();
                } catch (RefusMetier e) {
                    assertEquals(RefusMetier.Nature.CHAMBRE_PRISE, e.nature());
                    refusees.incrementAndGet();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            fils.add(t);
            t.start();
        }
        depart.countDown();
        for (Thread t : fils) {
            t.join();
        }
        assertEquals(1, reussies.get());
        assertEquals(5, refusees.get());
        assertEquals(1, lent.compter());
        assertNotEquals(0, reussies.get());
    }
}
