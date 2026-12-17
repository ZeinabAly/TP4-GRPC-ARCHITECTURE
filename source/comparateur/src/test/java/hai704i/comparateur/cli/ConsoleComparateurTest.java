package hai704i.comparateur.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hai704i.comparateur.metier.AgenceFactice;
import hai704i.comparateur.metier.Comparateur;
import hai704i.comparateur.metier.EchecAgence;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** La console pilotée par un script de saisie, face à de fausses agences : aucun réseau. */
class ConsoleComparateurTest {

    @TempDir
    Path photos;

    private String jouer(AgenceFactice agence, String saisie) throws Exception {
        ByteArrayOutputStream octets = new ByteArrayOutputStream();
        PrintStream sortie = new PrintStream(octets, true, StandardCharsets.UTF_8);
        Comparateur comparateur = new Comparateur(List.of(agence));
        new ConsoleComparateur(comparateur, comparateur.nomsAgences(),
                new BufferedReader(new StringReader(saisie)), sortie, false, f -> false, photos).executer();
        return octets.toString(StandardCharsets.UTF_8);
    }

    private static AgenceFactice agence() {
        return new AgenceFactice("agence-test").avecOffre("o1", "Hôtel Peyrou", 9000)
                .avecOffre("o2", "Hôtel Lent", 7000);
    }

    @Test
    void chercherClasseParPrixEtVoirDonneLeDetail() throws Exception {
        String s = jouer(agence(), "chercher\n2030-01-10\n2030-01-13\n2\n\nvoir 1\nquitter\n");
        int final_ = s.indexOf("Classement final");
        assertTrue(final_ >= 0, s);
        assertTrue(s.indexOf("Hôtel Lent", final_) < s.indexOf("Hôtel Peyrou", final_), s);
        assertTrue(s.contains("Hôtel : Hôtel Lent") || s.contains("Hôtel     : Hôtel Lent"), s);
        assertTrue(s.contains("Adresse"), s);
    }

    @Test
    void reserverPuisRejouerNeFaitQuUneReservation() throws Exception {
        AgenceFactice a = agence();
        String s = jouer(a, "chercher\n2030-01-10\n2030-01-13\n2\n\nreserver 1\nCAMARA\nZeinab\nrejouer\nquitter\n");
        assertTrue(s.contains("Réservation confirmée"), s);
        assertTrue(s.contains("REJEU reconnu"), s);
        assertEquals(1, a.reservationsReelles.get());
    }

    @Test
    void uneReservationIncertaineProposeDeRejouer() throws Exception {
        AgenceFactice a = agence();
        a.panneReservation = new EchecAgence(EchecAgence.Nature.TROP_LENT, "délai dépassé");
        String s = jouer(a, "chercher\n2030-01-10\n2030-01-13\n2\n\nreserver 1\nCAMARA\nZeinab\nrejouer\nquitter\n");
        assertTrue(s.contains("INCERTAIN"), s);
        assertTrue(s.contains("REJEU reconnu") || s.contains("Réservation confirmée"), s);
        assertEquals(1, a.reservationsReelles.get());
    }

    @Test
    void lesMauvaisesSaisiesNeFontPasPlanter() throws Exception {
        String s = jouer(agence(), "voir 1\nchercher\n2030-01-10\n2030-01-09\nchercher\nn'importe quoi\nvoir 9\nzzz\nquitter\n");
        assertTrue(s.contains("lancez d'abord"), s);
        assertTrue(s.contains("le départ doit être après l'arrivée"), s);
        assertTrue(s.contains("Commande inconnue"), s);
    }

    @Test
    void laPhotoEstEnregistree() throws Exception {
        jouer(agence(), "chercher\n2030-01-10\n2030-01-13\n2\n\nphoto 1\nquitter\n");
        try (var f = Files.list(photos)) {
            assertEquals(1, f.count());
        }
    }
}
