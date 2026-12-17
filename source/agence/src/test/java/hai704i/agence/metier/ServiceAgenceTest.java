package hai704i.agence.metier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Le MÉTIER de l'agence face à de faux hôtels : aucun réseau, aucun gRPC. */
class ServiceAgenceTest {

    static final Sejour SEJOUR = new Sejour("2026-12-20", "2026-12-23", 2);

    ExecutorService fils;
    List<String> evenements;
    EcouteurRecherche ecouteur;

    @BeforeEach
    void preparer() {
        fils = Executors.newCachedThreadPool();
        evenements = Collections.synchronizedList(new ArrayList<>());
        ecouteur = new EcouteurRecherche() {
            public void offre(OffreAgence o) {
                evenements.add("offre:" + o.id() + ":" + o.offre().prixSejourCentimes());
            }

            public void incident(IncidentHotel i) {
                evenements.add("echec:" + i.codeHotel() + ":" + i.cause());
            }
        };
    }

    @AfterEach
    void arreter() {
        fils.shutdownNow();
    }

    private ServiceAgence agence(PasserelleHotel... hotels) {
        return new ServiceAgence(List.of(hotels), fils);
    }

    @Test
    void lesOffresDUnHotelRapideArriventAvantCellesDUnHotelLent() throws Exception {
        FauxHotel rapide = new FauxHotel("rapide", "Hotel Rapide", 10_000);
        FauxHotel lent = new FauxHotel("lent", "Hotel Lent", 5_000);
        lent.barriere = new CountDownLatch(1);

        AtomicBoolean fini = new AtomicBoolean();
        Thread t = new Thread(() -> {
            agence(rapide, lent).rechercher(SEJOUR, null, ecouteur, () -> false);
            fini.set(true);
        });
        t.start();
        for (int i = 0; i < 100 && evenements.isEmpty(); i++) {
            Thread.sleep(20);
        }
        // l'offre du rapide est DÉJÀ arrivée, le lent n'a pas répondu et la recherche n'est pas finie
        assertEquals(List.of("offre:rapide|CH-0:10000"), evenements);
        assertFalse(fini.get());

        lent.barriere.countDown();
        t.join(2_000);
        assertTrue(fini.get());
        assertEquals(List.of("offre:rapide|CH-0:10000", "offre:lent|CH-0:5000"), evenements);
    }

    @Test
    void lesHotelsEnEchecSontNommesAvecLeurCauseEtLesAutresRepondent() {
        FauxHotel bon = new FauxHotel("bon", "Hotel Bon", 10_000);
        FauxHotel arrete = new FauxHotel("arrete", "Hotel Arrete");
        arrete.echec = new EchecHotel(EchecHotel.Nature.INJOIGNABLE, "hôtel injoignable");
        FauxHotel lent = new FauxHotel("lent", "Hotel Lent");
        lent.echec = new EchecHotel(EchecHotel.Nature.TROP_LENT, "pas de réponse dans le délai");
        FauxHotel refuse = new FauxHotel("refuse", "Hotel Refuse");
        refuse.echec = new EchecHotel(EchecHotel.Nature.IDENTITE_REFUSEE, "identité refusée");

        Bilan b = agence(bon, arrete, lent, refuse).rechercher(SEJOUR, null, ecouteur, () -> false);

        assertEquals(4, b.interroges());
        assertEquals(1, b.ayantRepondu());
        assertFalse(b.annule());
        assertTrue(evenements.contains("offre:bon|CH-0:10000"));
        assertTrue(evenements.contains("echec:arrete:INJOIGNABLE"));
        assertTrue(evenements.contains("echec:lent:TROP_LENT"));
        assertTrue(evenements.contains("echec:refuse:IDENTITE_REFUSEE"));
        // un refus n'est pas une panne ; un hôtel arrêté et un hôtel lent sont deux pannes distinctes
        assertFalse(EchecHotel.Nature.IDENTITE_REFUSEE.estUnePanne());
        assertTrue(EchecHotel.Nature.INJOIGNABLE.estUnePanne());
        assertNotEquals(EchecHotel.Nature.INJOIGNABLE, EchecHotel.Nature.TROP_LENT);
    }

    @Test
    void unHotelSansOffreAReponduSansEchec() {
        FauxHotel vide = new FauxHotel("vide", "Hotel Vide");
        Bilan b = agence(vide).rechercher(SEJOUR, null, ecouteur, () -> false);
        assertEquals(1, b.ayantRepondu());
        assertTrue(evenements.isEmpty());
    }

    @Test
    void unHotelQuiLeveUneExceptionImprevueEstUneErreurNommeeEtNonUneFuite() {
        PasserelleHotel casse = new FauxHotel("casse", "Hotel Casse") {
            @Override
            public ReponseRecherche rechercher(Sejour s, Long p) {
                throw new IllegalStateException("bug");
            }
        };
        Bilan b = agence(casse).rechercher(SEJOUR, null, ecouteur, () -> false);
        assertEquals(List.of("echec:casse:ERREUR_HOTEL"), evenements);
        assertEquals(0, b.ayantRepondu());
    }

    @Test
    void uneAnnulationArreteLEcouteEtInterrompLesAppelsEnCours() throws Exception {
        FauxHotel rapide = new FauxHotel("rapide", "Hotel Rapide", 10_000);
        FauxHotel bloque = new FauxHotel("bloque", "Hotel Bloque", 5_000);
        bloque.barriere = new CountDownLatch(1);          // ne répondra jamais
        AtomicBoolean annule = new AtomicBoolean();
        EcouteurRecherche annulant = new EcouteurRecherche() {
            public void offre(OffreAgence o) {
                evenements.add(o.id());
                attendreQueLHotelBloqueSoitEnCours(bloque);
                annule.set(true);                        // le comparateur « part » après la première offre
            }

            public void incident(IncidentHotel i) {
                evenements.add("echec:" + i.codeHotel());
            }
        };
        Bilan b = agence(rapide, bloque).rechercher(SEJOUR, null, annulant, annule::get);
        assertTrue(b.annule());
        assertEquals(List.of("rapide|CH-0"), evenements);
        for (int i = 0; i < 100 && !bloque.interrompu.get(); i++) {
            Thread.sleep(20);
        }
        assertTrue(bloque.interrompu.get(), "l'appel à l'hôtel bloqué doit être annulé");
    }

    private static void attendreQueLHotelBloqueSoitEnCours(FauxHotel h) {
        try {
            assertTrue(h.entre.await(2, java.util.concurrent.TimeUnit.SECONDS));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    void deuxHotelsAvecLesMemesIdentifiantsRestentDistinguesParLeCode() {
        FauxHotel a = new FauxHotel("a", "Hotel A", 10_000);
        FauxHotel b = new FauxHotel("b", "Hotel B", 11_000);
        agence(a, b).rechercher(SEJOUR, null, ecouteur, () -> false);
        assertTrue(evenements.contains("offre:a|CH-0:10000"));
        assertTrue(evenements.contains("offre:b|CH-0:11000"));
    }

    @Test
    void reserverAiguilleVersLeBonHotelEtTransmetLaCleTelleQuelle() {
        FauxHotel a = new FauxHotel("a", "Hotel A", 10_000);
        FauxHotel b = new FauxHotel("b", "Hotel B", 11_000);
        ReservationAgence r = agence(a, b).reserver("cle-du-comparateur", "b|CH-0", "Dupont", "Marie");
        assertEquals("B-REF", r.reference());
        assertEquals("Hotel B", r.nomHotel());
        assertEquals("cle-du-comparateur", b.derniereCle);       // la clé voyage jusqu'à l'hôtel
        assertEquals("CH-0", b.dernierIdRecu);                   // l'hôtel reçoit SON identifiant, sans préfixe
        assertEquals(null, a.derniereCle);
    }

    @Test
    void unIdentifiantIllisibleOuUnHotelInconnuSontDesRefusEtPasDesPannes() {
        ServiceAgence agence = agence(new FauxHotel("a", "Hotel A", 1));
        EchecHotel illisible = assertThrows(EchecHotel.class, () -> agence.consulter("sans-separateur"));
        assertEquals(EchecHotel.Nature.DEMANDE_REFUSEE, illisible.nature());
        EchecHotel inconnu = assertThrows(EchecHotel.class, () -> agence.consulter("zzz|CH-0"));
        assertEquals(EchecHotel.Nature.INTROUVABLE, inconnu.nature());
        assertFalse(inconnu.nature().estUnePanne());
    }

    @Test
    void lesRefusDeLHotelRemontentTelsQuels() {
        FauxHotel a = new FauxHotel("a", "Hotel A", 1);
        a.echec = new EchecHotel(EchecHotel.Nature.CHAMBRE_PRISE, "déjà prise");
        EchecHotel e = assertThrows(EchecHotel.class, () -> agence(a).reserver("k", "a|CH-0", "D", "M"));
        assertEquals(EchecHotel.Nature.CHAMBRE_PRISE, e.nature());
    }

    @Test
    void sansAucunHotelLaRechercheSeTermineAussiVide() {
        Bilan b = new ServiceAgence(List.of(), fils).rechercher(SEJOUR, null, ecouteur, () -> false);
        assertEquals(0, b.interroges());
    }
}
