package hai704i.hotel.serveur.grpc;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hai704i.hotel.contrat.v1.ConsulterRequete;
import hai704i.hotel.contrat.v1.HotelGrpc;
import hai704i.hotel.contrat.v1.ObtenirPhotoRequete;
import hai704i.hotel.contrat.v1.Offre;
import hai704i.hotel.contrat.v1.Personne;
import hai704i.hotel.contrat.v1.RechercherReponse;
import hai704i.hotel.contrat.v1.RechercherRequete;
import hai704i.hotel.contrat.v1.ReserverReponse;
import hai704i.hotel.contrat.v1.ReserverRequete;
import hai704i.hotel.contrat.v1.Sejour;
import hai704i.hotel.serveur.service.DepotMemoire;
import hai704i.hotel.serveur.service.JeuDEssai;
import io.grpc.ManagedChannel;
import io.grpc.Metadata;
import io.grpc.Server;
import io.grpc.ServerInterceptors;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.MetadataUtils;
import io.grpc.stub.StreamObserver;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * La couche gRPC de l'hôtel, appelée à travers un VRAI stub, sur un canal en mémoire, AVEC
 * l'intercepteur qui lit l'identité dans les métadonnées.
 * Ce qui est vérifié : les statuts de l'étape A1, l'identité, le rejeu, la photo,
 * et UN SEUL événement terminal par appel.
 */
class ServiceHotelGrpcTest {

    private Server serveur;
    private ManagedChannel canal;
    private ServiceHotelGrpc service;

    @BeforeEach
    void demarrer() throws Exception {
        service = new ServiceHotelGrpc(JeuDEssai.serviceHotel(new DepotMemoire()), Duration.ZERO);
        String nom = InProcessServerBuilder.generateName();
        serveur = InProcessServerBuilder.forName(nom)
                .directExecutor()
                .addService(ServerInterceptors.intercept(service, new InterceptionAppels()))
                .build()
                .start();
        canal = InProcessChannelBuilder.forName(nom).directExecutor().build();
    }

    @AfterEach
    void arreter() throws Exception {
        canal.shutdownNow().awaitTermination(1, TimeUnit.SECONDS);
        serveur.shutdownNow().awaitTermination(1, TimeUnit.SECONDS);
    }

    /** Un stub qui joint l'identité d'une agence à chaque appel (comme le fera l'agence). */
    private HotelGrpc.HotelBlockingStub stubDe(String agence, String secret) {
        Metadata m = new Metadata();
        if (agence != null) {
            m.put(InterceptionAppels.AGENCE_ID, agence);
            m.put(InterceptionAppels.AGENCE_SECRET, secret);
        }
        return HotelGrpc.newBlockingStub(canal).withInterceptors(MetadataUtils.newAttachHeadersInterceptor(m));
    }

    private HotelGrpc.HotelBlockingStub soleil() {
        return stubDe("agence-soleil", "secret-soleil");
    }

    private static Sejour sejour(String arrivee, String depart, int personnes) {
        return Sejour.newBuilder().setDateArrivee(arrivee).setDateDepart(depart).setNbPersonnes(personnes).build();
    }

    private static RechercherRequete recherche() {
        return RechercherRequete.newBuilder().setSejour(sejour("2026-12-20", "2026-12-23", 2)).build();
    }

    private static Status.Code code(Runnable appel) {
        return assertThrows(StatusRuntimeException.class, appel::run).getStatus().getCode();
    }

    @Test
    void uneRechercheRendLesOffresEtUnePrixDeCentimesEntiers() {
        RechercherReponse r = soleil().rechercher(recherche());
        assertEquals("Hotel Test", r.getHotel().getNom());
        assertEquals(2, r.getOffresCount());                       // T-2 et T-3 (T-1 n'a qu'un lit)
        Offre premiere = r.getOffres(0);
        assertEquals("T-2/2026-12-20/2026-12-23/2", premiere.getIdOffre());
        assertEquals(27_000, premiere.getPrixSejourCentimes());    // 90 % de 100,00 EUR x 3 nuits
        assertEquals(3, premiere.getNuits());
        assertTrue(premiere.getPhotoDisponible());
    }

    @Test
    void uneRechercheSansResultatEstUneListeVideEtPasUneErreur() {
        RechercherReponse r = soleil().rechercher(RechercherRequete.newBuilder()
                .setSejour(sejour("2026-12-20", "2026-12-23", 6)).build());
        assertEquals(0, r.getOffresCount());
    }

    @Test
    void lAbsenceDePlafondEtUnPlafondDeZeroNeSontPasLaMemeChose() {
        assertFalse(recherche().hasPrixMaxCentimes());
        RechercherRequete zero = recherche().toBuilder().setPrixMaxCentimes(0).build();
        assertTrue(zero.hasPrixMaxCentimes());
        assertEquals(Status.Code.INVALID_ARGUMENT, code(() -> soleil().rechercher(zero)));
    }

    @Test
    void laPhotoArriveEnBinaireAvecSonTypeDeMedia() {
        String id = soleil().rechercher(recherche()).getOffres(0).getIdOffre();
        var photo = soleil().obtenirPhoto(ObtenirPhotoRequete.newBuilder().setIdOffre(id).build());
        assertEquals("image/jpeg", photo.getTypeMedia());
        assertArrayEquals(new byte[]{1, 2, 3}, photo.getContenu().toByteArray());
    }

    @Test
    void chaqueRefusALeSienStatut() {
        // pas d'identité / secret faux : UNAUTHENTICATED
        assertEquals(Status.Code.UNAUTHENTICATED, code(() -> stubDe(null, null).rechercher(recherche())));
        assertEquals(Status.Code.UNAUTHENTICATED,
                code(() -> stubDe("agence-soleil", "FAUX").rechercher(recherche())));
        // connue mais non autorisée à réserver : PERMISSION_DENIED
        ReserverRequete demande = reservation("cle-v", "T-2/2026-12-20/2026-12-23/2");
        assertEquals(Status.Code.PERMISSION_DENIED,
                code(() -> stubDe("agence-vitrine", "secret-vitrine").reserver(demande)));
        // dates incohérentes : INVALID_ARGUMENT
        assertEquals(Status.Code.INVALID_ARGUMENT, code(() -> soleil().rechercher(RechercherRequete.newBuilder()
                .setSejour(sejour("2026-12-23", "2026-12-20", 2)).build())));
        // offre inconnue : NOT_FOUND
        assertEquals(Status.Code.NOT_FOUND, code(() -> soleil().consulter(
                ConsulterRequete.newBuilder().setIdOffre("T-99/2026-12-20/2026-12-23/2").build())));
        // chambre prise : ABORTED
        soleil().reserver(demande);
        assertEquals(Status.Code.ABORTED,
                code(() -> stubDe("agence-horizon", "secret-horizon").reserver(reservation("autre", "T-2/2026-12-20/2026-12-23/2"))));
    }

    private static ReserverRequete reservation(String cle, String idOffre) {
        return ReserverRequete.newBuilder().setCleIdempotence(cle).setIdOffre(idOffre)
                .setClient(Personne.newBuilder().setNom("Dupont").setPrenom("Marie")).build();
    }

    @Test
    void rejouerUneReservationRendLaMemeReference() {
        ReserverRequete demande = reservation("cle-rejeu", "T-2/2026-12-20/2026-12-23/2");
        ReserverReponse a = soleil().reserver(demande);
        ReserverReponse b = soleil().reserver(demande);
        assertEquals(a.getReference(), b.getReference());
        assertFalse(a.getRejeu());
        assertTrue(b.getRejeu());
    }

    /** Un observateur qui compte les événements, pour prouver qu'il n'y en a qu'un de terminal. */
    static final class Compteur<T> implements StreamObserver<T> {
        int messages;
        int terminaux;
        Status statut;

        public void onNext(T v) { messages++; }
        public void onError(Throwable t) { terminaux++; statut = Status.fromThrowable(t); }
        public void onCompleted() { terminaux++; statut = Status.OK; }
    }

    @Test
    void unRefusEstUnSeulEvenementTerminalSansMessage() {
        Compteur<RechercherReponse> c = new Compteur<>();
        service.rechercher(recherche(), c);          // appelé directement : pas d'identité dans le Context
        assertEquals(0, c.messages);
        assertEquals(1, c.terminaux);
        assertEquals(Status.Code.UNAUTHENTICATED, c.statut.getCode());
    }
}
