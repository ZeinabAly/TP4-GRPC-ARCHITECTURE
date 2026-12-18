package hai704i.comparateur.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.protobuf.ByteString;
import hai704i.agence.contrat.v1.AgenceGrpc;
import hai704i.agence.contrat.v1.Bilan;
import hai704i.agence.contrat.v1.CauseEchec;
import hai704i.agence.contrat.v1.ConsulterReponse;
import hai704i.agence.contrat.v1.ConsulterRequete;
import hai704i.agence.contrat.v1.EvenementRecherche;
import hai704i.agence.contrat.v1.HotelEnEchec;
import hai704i.agence.contrat.v1.ObtenirPhotoReponse;
import hai704i.agence.contrat.v1.ObtenirPhotoRequete;
import hai704i.agence.contrat.v1.OffreAgence;
import hai704i.agence.contrat.v1.RechercherRequete;
import hai704i.agence.contrat.v1.ReserverReponse;
import hai704i.agence.contrat.v1.ReserverRequete;
import hai704i.comparateur.metier.Annulation;
import hai704i.comparateur.metier.Confirmation;
import hai704i.comparateur.metier.EchecAgence;
import hai704i.comparateur.metier.EcouteurAgence;
import hai704i.comparateur.metier.Incident;
import hai704i.comparateur.metier.Offre;
import hai704i.comparateur.metier.Sejour;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.StreamObserver;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
   La couche cliente gRPC du comparateur, face à une FAUSSE agence écrite ici (le comparateur ne
   dépend que du contrat de l'agence). Vérifie : plafond présent/absent, flux lu au fil de l'eau,
   annulation propagée à l'agence, deadline, rejeu avec la même clé, et la traduction de chaque statut.
 */
class ClientAgenceTest {

    static final Sejour SEJOUR = new Sejour("2030-01-10", "2030-01-13", 2);

    static OffreAgence offre(String id, long prix) {
        return OffreAgence.newBuilder().setIdOffre(id).setNomHotel("Hôtel " + id).setEtoiles(3).setVille("Montpellier")
                .setAdresse("1 Rue X").setTypeChambre("Double").setNbLits(2).setNuits(3)
                .setPrixSejourCentimes(prix).setPhotoDisponible(true).build();
    }

    static final class FausseAgence extends AgenceGrpc.AgenceImplBase {
        final AtomicReference<RechercherRequete> derniereRecherche = new AtomicReference<>();
        final List<String> clesRecues = Collections.synchronizedList(new ArrayList<>());
        final AtomicBoolean fluxAnnule = new AtomicBoolean();
        final CountDownLatch fluxDemarre = new CountDownLatch(1);
        final CountDownLatch fluxAnnuleSignal = new CountDownLatch(1);
        volatile boolean fluxSansFin;

        @Override
        public void rechercher(RechercherRequete r, StreamObserver<EvenementRecherche> sortie) {
            derniereRecherche.set(r);
            var obs = (io.grpc.stub.ServerCallStreamObserver<EvenementRecherche>) sortie;
            obs.setOnCancelHandler(() -> {
                fluxAnnule.set(true);
                fluxAnnuleSignal.countDown();
            });
            sortie.onNext(EvenementRecherche.newBuilder().setOffre(offre("a", 9000)).build());
            sortie.onNext(EvenementRecherche.newBuilder().setEchec(HotelEnEchec.newBuilder().setNomHotel("Hôtel Lent")
                    .setCause(CauseEchec.CAUSE_TROP_LENT).setDetail("pas de réponse")).build());
            fluxDemarre.countDown();
            if (fluxSansFin) {
                return;                                  // le flux reste ouvert jusqu'à l'annulation
            }
            sortie.onNext(EvenementRecherche.newBuilder()
                    .setBilan(Bilan.newBuilder().setHotelsInterroges(2).setHotelsAyantRepondu(1)).build());
            sortie.onCompleted();
        }

        @Override
        public void consulter(ConsulterRequete r, StreamObserver<ConsulterReponse> sortie) {
            String id = r.getIdOffre();
            if (id.equals("lent")) {
                try {
                    Thread.sleep(600);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                sortie.onNext(ConsulterReponse.getDefaultInstance());
                sortie.onCompleted();
                return;
            }
            if (id.matches("[A-Z_]+")) {
                sortie.onError(Status.fromCode(Status.Code.valueOf(id)).withDescription("décrit par l'agence")
                        .asRuntimeException());
                return;
            }
            sortie.onNext(ConsulterReponse.newBuilder().setOffre(offre(id, 9000)).build());
            sortie.onCompleted();
        }

        @Override
        public void obtenirPhoto(ObtenirPhotoRequete r, StreamObserver<ObtenirPhotoReponse> sortie) {
            sortie.onNext(ObtenirPhotoReponse.newBuilder().setContenu(ByteString.copyFrom(new byte[]{1, 2, 3}))
                    .setTypeMedia("image/png").build());
            sortie.onCompleted();
        }

        @Override
        public void reserver(ReserverRequete r, StreamObserver<ReserverReponse> sortie) {
            boolean rejeu = clesRecues.contains(r.getCleIdempotence());
            clesRecues.add(r.getCleIdempotence());
            sortie.onNext(ReserverReponse.newBuilder().setReference("REF-1").setRejeu(rejeu).setIdOffre(r.getIdOffre())
                    .setPrixSejourCentimes(9000).setNomHotel("Hôtel a").build());
            sortie.onCompleted();
        }
    }

    static final class Journal implements EcouteurAgence {
        final List<Offre> offres = Collections.synchronizedList(new ArrayList<>());
        final List<Incident> incidents = Collections.synchronizedList(new ArrayList<>());
        volatile int interroges = -1;
        volatile int repondu = -1;

        public void offre(Offre o) {
            offres.add(o);
        }

        public void hotelEnEchec(Incident i) {
            incidents.add(i);
        }

        public void bilan(int a, int b) {
            interroges = a;
            repondu = b;
        }
    }

    private FausseAgence fausse;
    private Server serveur;
    private ManagedChannel canal;
    private ClientAgence client;

    @BeforeEach
    void demarrer() throws Exception {
        fausse = new FausseAgence();
        String nom = "agence-" + System.nanoTime();
        serveur = InProcessServerBuilder.forName(nom).directExecutor().addService(fausse).build().start();
        canal = InProcessChannelBuilder.forName(nom).directExecutor().build();
        client = new ClientAgence("agence-test", canal, 300, 2000, 2000);
    }

    @AfterEach
    void arreter() throws Exception {
        canal.shutdownNow();
        serveur.shutdownNow();
        serveur.awaitTermination(2, TimeUnit.SECONDS);
    }

    @Test
    void laRechercheLitLeFluxEtTraduitOffresIncidentsEtBilan() {
        Journal j = new Journal();
        client.rechercher(SEJOUR, null, j, new Annulation());
        assertEquals(1, j.offres.size());
        assertEquals(9000, j.offres.get(0).prixCentimes());
        assertEquals("agence-test", j.offres.get(0).agence());
        assertEquals(Incident.Cause.HOTEL_TROP_LENT, j.incidents.get(0).cause());
        assertEquals(2, j.interroges);
        assertEquals(1, j.repondu);
    }

    @Test
    void lePlafondEstPoseSeulementSiIlExiste() {
        client.rechercher(SEJOUR, null, new Journal(), new Annulation());
        assertFalse(fausse.derniereRecherche.get().hasPrixMaxCentimes());
        client.rechercher(SEJOUR, 0L, new Journal(), new Annulation());
        assertTrue(fausse.derniereRecherche.get().hasPrixMaxCentimes());      // 0 est un plafond, pas une absence
        assertEquals(0, fausse.derniereRecherche.get().getPrixMaxCentimes());
        client.rechercher(SEJOUR, 12_000L, new Journal(), new Annulation());
        assertEquals(12_000, fausse.derniereRecherche.get().getPrixMaxCentimes());
    }

    @Test
    void annulerInterrompLAppelEtPrevientLAgence() throws Exception {
        fausse.fluxSansFin = true;
        Annulation annulation = new Annulation();
        Journal j = new Journal();
        Thread fil = new Thread(() -> client.rechercher(SEJOUR, null, j, annulation));
        fil.start();
        assertTrue(fausse.fluxDemarre.await(2, TimeUnit.SECONDS));
        annulation.annuler();
        fil.join(2000);
        assertFalse(fil.isAlive(), "le client doit rendre la main après l'annulation");
        assertTrue(fausse.fluxAnnuleSignal.await(2, TimeUnit.SECONDS), "l'agence doit apprendre l'annulation");
        assertTrue(fausse.fluxAnnule.get());
    }

    @Test
    void consulterPhotoEtReserverSontTraduits() {
        assertEquals("a", client.consulter("a").id());
        var p = client.photo("a");
        assertEquals("image/png", p.typeMedia());
        assertEquals(3, p.contenu().length);
        Confirmation c = client.reserver("cle-1", "a", "CAMARA", "Zeinab");
        assertEquals("REF-1", c.reference());
        assertFalse(c.rejeu());
    }

    @Test
    void rejouerAvecLaMemeCleEstReconnuCommeUnRejeu() {
        client.reserver("cle-1", "a", "CAMARA", "Zeinab");
        Confirmation c = client.reserver("cle-1", "a", "CAMARA", "Zeinab");
        assertTrue(c.rejeu());
        assertEquals(List.of("cle-1", "cle-1"), fausse.clesRecues);
    }

    @Test
    void chaqueStatutDevientLaBonneNature() {
        assertNature("INVALID_ARGUMENT", EchecAgence.Nature.DEMANDE_INVALIDE);
        assertNature("NOT_FOUND", EchecAgence.Nature.INTROUVABLE);
        assertNature("ABORTED", EchecAgence.Nature.CHAMBRE_PRISE);
        assertNature("PERMISSION_DENIED", EchecAgence.Nature.NON_AUTORISEE);
        assertNature("FAILED_PRECONDITION", EchecAgence.Nature.AGENCE_MAL_CONFIGUREE);
        assertNature("INTERNAL", EchecAgence.Nature.ERREUR);
        assertNature("UNAVAILABLE", EchecAgence.Nature.INDISPONIBLE);
        assertNature("DEADLINE_EXCEEDED", EchecAgence.Nature.TROP_LENT);
    }

    private void assertNature(String statut, EchecAgence.Nature attendue) {
        EchecAgence e = assertThrows(EchecAgence.class, () -> client.consulter(statut));
        assertEquals(attendue, e.nature(), statut);
    }

    @Test
    void uneAgenceLenteDepasseLaDeadlineDuClient() {
        EchecAgence e = assertThrows(EchecAgence.class, () -> client.consulter("lent"));
        assertEquals(EchecAgence.Nature.TROP_LENT, e.nature());
        assertTrue(e.nature().incertain());
    }

    @Test
    void uneAgenceArreteeEstInjoignable() throws Exception {
        serveur.shutdownNow();
        serveur.awaitTermination(2, TimeUnit.SECONDS);
        EchecAgence e = assertThrows(EchecAgence.class, () -> client.consulter("a"));
        assertEquals(EchecAgence.Nature.INDISPONIBLE, e.nature());
    }
}
