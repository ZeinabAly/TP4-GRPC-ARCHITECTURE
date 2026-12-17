package hai704i.comparateur.metier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Le MÉTIER du comparateur face à de fausses agences : aucun réseau, aucun gRPC. */
class ComparateurTest {

    static final Sejour SEJOUR = new Sejour("2026-12-20", "2026-12-23", 2);

    /** Note ce que reçoit l'interface, dans l'ordre. */
    static final class Journal implements EcouteurRecherche {
        final List<String> evenements = Collections.synchronizedList(new ArrayList<>());
        volatile List<Offre> classement;
        volatile boolean annulee;
        final AtomicBoolean chevauchement = new AtomicBoolean();
        private final AtomicBoolean occupe = new AtomicBoolean();

        private void entrer() {
            if (!occupe.compareAndSet(false, true)) {
                chevauchement.set(true);
            }
        }

        private void sortir() {
            occupe.set(false);
        }

        public void offre(Offre o) {
            entrer();
            evenements.add("offre:" + o.agence() + ":" + o.prixCentimes());
            sortir();
        }

        public void incident(Incident i) {
            entrer();
            evenements.add("incident:" + i.cause());
            sortir();
        }

        public void fin(List<Offre> c, boolean a) {
            entrer();
            classement = c;
            annulee = a;
            evenements.add("fin");
            sortir();
        }
    }

    Journal journal;
    AgenceFactice soleil;
    AgenceFactice horizon;

    @BeforeEach
    void preparer() {
        journal = new Journal();
        // la MÊME chambre (peyrou|P-102) proposée par deux agences à deux prix
        soleil = new AgenceFactice("Soleil").avecOffre("peyrou|P-102", "Hotel du Peyrou", 27_000)
                .avecOffre("saintroch|S-2", "Hotel Saint-Roch", 25_650);
        horizon = new AgenceFactice("Horizon").avecOffre("peyrou|P-102", "Hotel du Peyrou", 31_500);
    }

    @Test
    void leClassementFinalEstParPrixEtMontreLaMemeChambreADeuxPrix() throws Exception {
        Recherche r = new Comparateur(List.of(soleil, horizon)).rechercher(SEJOUR, null, journal);
        r.attendre();
        assertFalse(journal.annulee);
        assertEquals(List.of(25_650L, 27_000L, 31_500L),
                journal.classement.stream().map(Offre::prixCentimes).toList());
        // la même chambre (même identifiant) apparaît deux fois, avec deux prix et deux agences
        List<Offre> peyrou = journal.classement.stream().filter(o -> o.id().equals("peyrou|P-102")).toList();
        assertEquals(2, peyrou.size());
        assertEquals(List.of("Soleil", "Horizon"), peyrou.stream().map(Offre::agence).toList());
        assertEquals("fin", journal.evenements.get(journal.evenements.size() - 1));
        assertFalse(journal.chevauchement.get(), "l'écouteur ne doit jamais être appelé deux fois en même temps");
    }

    @Test
    void uneAgenceAbsenteNEmpecheQueSonPropreRetrait() throws Exception {
        horizon.panneRecherche = new EchecAgence(EchecAgence.Nature.INDISPONIBLE, "agence injoignable");
        Recherche r = new Comparateur(List.of(soleil, horizon)).rechercher(SEJOUR, null, journal);
        r.attendre();
        assertEquals(2, journal.classement.size());                      // les offres de Soleil sont là
        assertTrue(journal.evenements.contains("incident:AGENCE_INJOIGNABLE"));
    }

    @Test
    void lesHotelsEnEchecDUneAgenceRemontentAvecLeurCause() throws Exception {
        soleil.incidents.add(new Incident("Soleil", "Hotel Lent", Incident.Cause.HOTEL_TROP_LENT, "délai"));
        new Comparateur(List.of(soleil)).rechercher(SEJOUR, null, journal).attendre();
        assertTrue(journal.evenements.contains("incident:HOTEL_TROP_LENT"));
        assertEquals(2, journal.classement.size());
        assertEquals("Soleil / Hotel Lent : hôtel trop lent (délai)", soleil.incidents.get(0).texte());
    }

    @Test
    void lesOffresDeLAgenceRapideArriventAvantQueLaLenteAitRepondu() throws Exception {
        horizon.barriere = new CountDownLatch(1);
        Recherche r = new Comparateur(List.of(soleil, horizon)).rechercher(SEJOUR, null, journal);
        for (int i = 0; i < 100 && journal.evenements.size() < 2; i++) {
            Thread.sleep(20);
        }
        assertEquals(2, journal.evenements.size());                      // les 2 offres de Soleil
        assertFalse(r.attendre(100, TimeUnit.MILLISECONDS), "la recherche n'est pas finie : Horizon n'a pas répondu");
        horizon.barriere.countDown();
        assertTrue(r.attendre(2, TimeUnit.SECONDS));
        assertEquals(3, journal.classement.size());
    }

    @Test
    void annulerRendUnClassementPartielEtPrevientLAgenceLente() throws Exception {
        horizon.barriere = new CountDownLatch(1);                         // ne répondra jamais
        Recherche r = new Comparateur(List.of(soleil, horizon)).rechercher(SEJOUR, null, journal);
        for (int i = 0; i < 100 && journal.evenements.size() < 2; i++) {
            Thread.sleep(20);
        }
        r.annuler();
        assertTrue(r.attendre(2, TimeUnit.SECONDS));
        assertTrue(journal.annulee);
        assertEquals(2, journal.classement.size());
        assertTrue(horizon.interrompue.get());
    }

    @Test
    void sansAgenceLaRechercheSeTermineVide() throws Exception {
        new Comparateur(List.of()).rechercher(SEJOUR, null, journal).attendre();
        assertTrue(journal.classement.isEmpty());
    }

    @Test
    void rejouerLaMemeDemandeNeCreePasDeDoublon() {
        Comparateur c = new Comparateur(List.of(soleil, horizon));
        Offre offre = soleil.offres.get(0);
        DemandeReservation demande = c.nouvelleDemande(offre, "Dupont", "Marie");
        Confirmation a = c.reserver(demande);
        Confirmation b = c.reserver(demande);
        assertFalse(a.rejeu());
        assertTrue(b.rejeu());
        assertEquals(a.reference(), b.reference());
        assertEquals(1, soleil.reservationsReelles.get());
        // une NOUVELLE demande (nouvelle clé) est une nouvelle réservation
        Confirmation autre = c.reserver(c.nouvelleDemande(offre, "Dupont", "Marie"));
        assertFalse(autre.rejeu());
        assertEquals(2, soleil.reservationsReelles.get());
    }

    @Test
    void apresUneReponsePerdueLeRejeuRetrouveLaMemeReservation() {
        Comparateur c = new Comparateur(List.of(soleil));
        DemandeReservation demande = c.nouvelleDemande(soleil.offres.get(0), "Dupont", "Marie");
        // la réponse est « perdue » : l'agence a réservé, mais l'appelant reçoit un délai dépassé
        Confirmation reelle = soleil.reserver(demande.cle(), demande.offre().id(), "Dupont", "Marie");
        soleil.panneReservation = new EchecAgence(EchecAgence.Nature.TROP_LENT, "délai");
        EchecAgence e = assertThrows(EchecAgence.class, () -> c.reserver(demande));
        assertTrue(e.nature().incertain());
        Confirmation rejouee = c.reserver(demande);                      // même demande, même clé
        assertEquals(reelle.reference(), rejouee.reference());
        assertTrue(rejouee.rejeu());
        assertEquals(1, soleil.reservationsReelles.get());
    }

    @Test
    void lesRefusNeSontPasIncertains() {
        assertFalse(EchecAgence.Nature.CHAMBRE_PRISE.incertain());
        assertFalse(EchecAgence.Nature.AGENCE_MAL_CONFIGUREE.incertain());
        assertTrue(EchecAgence.Nature.INDISPONIBLE.incertain());
        assertTrue(EchecAgence.Nature.TROP_LENT.incertain());
    }

    @Test
    void lesMontantsSontEnCentimesEtSAffichentEnEuros() {
        assertEquals("270,00 EUR", Montants.euros(27_000));
        assertEquals("1 234,50 EUR", Montants.euros(123_450));
        assertEquals(25_000, Montants.centimes("250"));
        assertEquals(25_050, Montants.centimes("250,50"));
        assertThrows(IllegalArgumentException.class, () -> Montants.centimes("abc"));
        assertThrows(IllegalArgumentException.class, () -> Montants.centimes("0"));
    }
}
