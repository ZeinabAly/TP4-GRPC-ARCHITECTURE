package hai704i.agence.grpc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hai704i.agence.contrat.v1.AgenceGrpc;
import hai704i.agence.contrat.v1.CauseEchec;
import hai704i.agence.contrat.v1.EvenementRecherche;
import hai704i.agence.contrat.v1.Personne;
import hai704i.agence.contrat.v1.RechercherRequete;
import hai704i.agence.contrat.v1.ReserverRequete;
import hai704i.agence.contrat.v1.Sejour;
import hai704i.agence.metier.EchecHotel;
import hai704i.agence.metier.FauxHotel;
import hai704i.agence.metier.ServiceAgence;
import io.grpc.Context;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * L'agence en tant que SERVEUR, appelée par un vrai stub sur un canal en mémoire, au-dessus de faux
 * hôtels : le flux (offres, échecs nommés, bilan en dernier), l'annulation, les statuts des unaires.
 */
class ServiceAgenceGrpcTest {

    private ExecutorService fils;
    private Server serveur;
    private ManagedChannel canal;
    private AgenceGrpc.AgenceBlockingStub stub;
    private FauxHotel rapide;
    private FauxHotel arrete;
    private FauxHotel bloque;

    @BeforeEach
    void demarrer() throws Exception {
        fils = Executors.newCachedThreadPool();
        rapide = new FauxHotel("rapide", "Hotel Rapide", 10_000);
        arrete = new FauxHotel("arrete", "Hotel Arrete");
        arrete.echec = new EchecHotel(EchecHotel.Nature.INJOIGNABLE, "hôtel injoignable");
        bloque = new FauxHotel("bloque", "Hotel Bloque", 5_000);
        String nom = InProcessServerBuilder.generateName();
        // pas de directExecutor : le flux bloque son fil le temps de la recherche
        serveur = InProcessServerBuilder.forName(nom)
                .addService(new ServiceAgenceGrpc(new ServiceAgence(List.of(rapide, arrete, bloque), fils)))
                .build().start();
        canal = InProcessChannelBuilder.forName(nom).build();
        stub = AgenceGrpc.newBlockingStub(canal);
    }

    @AfterEach
    void arreter() throws Exception {
        canal.shutdownNow().awaitTermination(1, TimeUnit.SECONDS);
        serveur.shutdownNow().awaitTermination(1, TimeUnit.SECONDS);
        fils.shutdownNow();
    }

    private static RechercherRequete recherche() {
        return RechercherRequete.newBuilder().setSejour(Sejour.newBuilder()
                .setDateArrivee("2026-12-20").setDateDepart("2026-12-23").setNbPersonnes(2)).build();
    }

    @Test
    void leFluxRendLesOffresLesEchecsNommesPuisLeBilanEnDernier() {
        List<EvenementRecherche> evenements = new ArrayList<>();
        stub.rechercher(recherche()).forEachRemaining(evenements::add);

        EvenementRecherche dernier = evenements.get(evenements.size() - 1);
        assertEquals(EvenementRecherche.EvenementCase.BILAN, dernier.getEvenementCase());
        assertEquals(3, dernier.getBilan().getHotelsInterroges());
        assertEquals(2, dernier.getBilan().getHotelsAyantRepondu());

        long offres = evenements.stream().filter(e -> e.hasOffre()).count();
        assertEquals(2, offres);
        EvenementRecherche echec = evenements.stream().filter(e -> e.hasEchec()).findFirst().orElseThrow();
        assertEquals("arrete", echec.getEchec().getCodeHotel());
        assertEquals(CauseEchec.CAUSE_INJOIGNABLE, echec.getEchec().getCause());
        assertTrue(evenements.stream().filter(e -> e.hasOffre())
                .anyMatch(e -> e.getOffre().getIdOffre().equals("rapide|CH-0")));
    }

    @Test
    void unHotelBloqueNeRetientPasLesOffresDesAutres() throws Exception {
        bloque.barriere = new CountDownLatch(1);
        Iterator<EvenementRecherche> flux = stub.rechercher(recherche());
        // les premiers événements (offre du rapide, échec de l'arrêté) arrivent SANS attendre le bloqué
        EvenementRecherche premier = flux.next();
        EvenementRecherche deuxieme = flux.next();
        assertTrue(premier.hasOffre() || premier.hasEchec());
        assertTrue(deuxieme.hasOffre() || deuxieme.hasEchec());
        assertFalse(premier.hasBilan());
        bloque.barriere.countDown();
        int restants = 0;
        while (flux.hasNext()) {
            flux.next();
            restants++;
        }
        assertEquals(2, restants);                                 // l'offre du bloqué, puis le bilan
    }

    @Test
    void annulerCoteComparateurInterrompLesAppelsDeLAgenceAuxHotels() throws Exception {
        bloque.barriere = new CountDownLatch(1);                    // ne répondra jamais
        Context.CancellableContext contexte = Context.current().withCancellation();
        Iterator<EvenementRecherche> flux = contexte.call(() -> stub.rechercher(recherche()));
        flux.next();                                                // au moins un événement reçu
        assertTrue(bloque.entre.await(2, TimeUnit.SECONDS));        // l'appel à l'hôtel bloqué est bien parti
        contexte.cancel(null);                                      // le comparateur abandonne
        for (int i = 0; i < 100 && !bloque.interrompu.get(); i++) {
            Thread.sleep(30);
        }
        assertTrue(bloque.interrompu.get(), "l'agence doit cesser d'attendre l'hôtel bloqué");
    }

    @Test
    void lesUnairesTransmettentLaCleEtTraduisentLesRefus() {
        var r = stub.reserver(ReserverRequete.newBuilder().setCleIdempotence("cle-42").setIdOffre("rapide|CH-0")
                .setClient(Personne.newBuilder().setNom("Dupont").setPrenom("Marie")).build());
        assertEquals("RAPIDE-REF", r.getReference());
        assertEquals("cle-42", rapide.derniereCle);

        StatusRuntimeException e = assertThrows(StatusRuntimeException.class, () -> stub.reserver(
                ReserverRequete.newBuilder().setCleIdempotence("k").setIdOffre("arrete|CH-0")
                        .setClient(Personne.newBuilder().setNom("D").setPrenom("M")).build()));
        assertEquals(Status.Code.UNAVAILABLE, e.getStatus().getCode());       // hôtel arrêté
        StatusRuntimeException inconnu = assertThrows(StatusRuntimeException.class, () -> stub.reserver(
                ReserverRequete.newBuilder().setCleIdempotence("k").setIdOffre("zzz|CH-0").build()));
        assertEquals(Status.Code.NOT_FOUND, inconnu.getStatus().getCode());
    }
}
