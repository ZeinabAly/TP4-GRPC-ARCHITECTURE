package hai704i.agence.hotel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.protobuf.ByteString;
import hai704i.agence.metier.EchecHotel;
import hai704i.agence.metier.Sejour;
import hai704i.hotel.contrat.v1.ConsulterReponse;
import hai704i.hotel.contrat.v1.ConsulterRequete;
import hai704i.hotel.contrat.v1.HotelGrpc;
import hai704i.hotel.contrat.v1.ObtenirPhotoReponse;
import hai704i.hotel.contrat.v1.ObtenirPhotoRequete;
import hai704i.hotel.contrat.v1.Offre;
import hai704i.hotel.contrat.v1.RechercherReponse;
import hai704i.hotel.contrat.v1.RechercherRequete;
import io.grpc.Metadata;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.ServerInterceptors;
import io.grpc.Status;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.StreamObserver;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * La couche cliente gRPC de l'agence, face à un FAUX hôtel écrit ici : l'agence ne dépend pas du
 * projet hôtel, seulement de son contrat. Vérifie : métadonnées jointes, présence explicite du plafond,
 * deadline, et la traduction de CHAQUE statut dans le vocabulaire de l'agence.
 */
class ClientHotelTest {

    /** Le faux hôtel : le « id_offre » demandé dit quel statut renvoyer ("NOT_FOUND", "lent"...). */
    static final class FauxHotelGrpc extends HotelGrpc.HotelImplBase {
        final AtomicReference<RechercherRequete> derniereRecherche = new AtomicReference<>();

        @Override
        public void rechercher(RechercherRequete r, StreamObserver<RechercherReponse> reponse) {
            derniereRecherche.set(r);
            reponse.onNext(RechercherReponse.newBuilder()
                    .setHotel(hai704i.hotel.contrat.v1.InfoHotel.newBuilder().setNom("Faux Hotel").setEtoiles(3)
                            .setAdresse(hai704i.hotel.contrat.v1.Adresse.newBuilder()
                                    .setVille("Montpellier").setRue("Rue X").setNumero("1").setPays("France")))
                    .addOffres(Offre.newBuilder().setIdOffre("F-1/2026-12-20/2026-12-23/2").setTypeChambre("Double")
                            .setNbLits(2).setNuits(3).setPrixSejourCentimes(27_000))
                    .build());
            reponse.onCompleted();
        }

        @Override
        public void consulter(ConsulterRequete r, StreamObserver<ConsulterReponse> reponse) {
            if (r.getIdOffre().equals("lent")) {
                try {
                    Thread.sleep(600);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                reponse.onNext(ConsulterReponse.getDefaultInstance());
                reponse.onCompleted();
                return;
            }
            reponse.onError(Status.fromCode(Status.Code.valueOf(r.getIdOffre()))
                    .withDescription("décrit par l'hôtel").asRuntimeException());
        }

        @Override
        public void obtenirPhoto(ObtenirPhotoRequete r, StreamObserver<ObtenirPhotoReponse> reponse) {
            reponse.onNext(ObtenirPhotoReponse.newBuilder()
                    .setContenu(ByteString.copyFrom(new byte[]{1, 2, 3})).setTypeMedia("image/png").build());
            reponse.onCompleted();
        }
    }

    private Server serveur;
    private ManagedChannel canal;
    private FauxHotelGrpc faux;
    private final AtomicReference<Metadata> entetesRecus = new AtomicReference<>();
    private ClientHotel client;

    @BeforeEach
    void demarrer() throws Exception {
        faux = new FauxHotelGrpc();
        ServerInterceptor espion = new ServerInterceptor() {
            @Override
            public <Q, R> ServerCall.Listener<Q> interceptCall(ServerCall<Q, R> appel, Metadata entetes,
                                                               ServerCallHandler<Q, R> suite) {
                entetesRecus.set(entetes);
                return suite.startCall(appel, entetes);
            }
        };
        String nom = InProcessServerBuilder.generateName();
        serveur = InProcessServerBuilder.forName(nom)
                .addService(ServerInterceptors.intercept(faux, espion)).build().start();
        canal = InProcessChannelBuilder.forName(nom).build();
        client = new ClientHotel("faux", "Faux Hotel", canal, "agence-test", "secret-test", 250, 250);
    }

    @AfterEach
    void arreter() throws Exception {
        canal.shutdownNow().awaitTermination(1, TimeUnit.SECONDS);
        serveur.shutdownNow().awaitTermination(1, TimeUnit.SECONDS);
    }

    private EchecHotel echec(String codeStatut) {
        return assertThrows(EchecHotel.class, () -> client.consulter(codeStatut));
    }

    @Test
    void lIdentiteDeLAgenceVoyageDansLesMetadonneesEtPasDansLeMessage() {
        client.rechercher(new Sejour("2026-12-20", "2026-12-23", 2), null);
        assertEquals("agence-test", entetesRecus.get().get(ClientHotel.AGENCE_ID));
        assertEquals("secret-test", entetesRecus.get().get(ClientHotel.AGENCE_SECRET));
    }

    @Test
    void lePlafondNEstPoseQueSiIlExiste() {
        Sejour s = new Sejour("2026-12-20", "2026-12-23", 2);
        client.rechercher(s, null);
        assertFalse(faux.derniereRecherche.get().hasPrixMaxCentimes());
        client.rechercher(s, 30_000L);
        assertTrue(faux.derniereRecherche.get().hasPrixMaxCentimes());
        assertEquals(30_000, faux.derniereRecherche.get().getPrixMaxCentimes());
    }

    @Test
    void lesMessagesDeviennentDesObjetsDuMetier() {
        var r = client.rechercher(new Sejour("2026-12-20", "2026-12-23", 2), null);
        assertEquals("Faux Hotel", r.hotel().nom());
        assertEquals("1 Rue X, Montpellier, France", r.hotel().adresse());
        assertEquals(27_000, r.offres().get(0).prixSejourCentimes());
        var p = client.photo("n'importe");
        assertEquals("image/png", p.typeMedia());
        assertEquals(3, p.contenu().length);
    }

    @Test
    void chaqueStatutAUneNatureEtLesRefusNeSontPasDesPannes() {
        assertEquals(EchecHotel.Nature.INJOIGNABLE, echec("UNAVAILABLE").nature());
        assertEquals(EchecHotel.Nature.IDENTITE_REFUSEE, echec("UNAUTHENTICATED").nature());
        assertEquals(EchecHotel.Nature.NON_AUTORISEE, echec("PERMISSION_DENIED").nature());
        assertEquals(EchecHotel.Nature.DEMANDE_REFUSEE, echec("INVALID_ARGUMENT").nature());
        assertEquals(EchecHotel.Nature.INTROUVABLE, echec("NOT_FOUND").nature());
        assertEquals(EchecHotel.Nature.CHAMBRE_PRISE, echec("ABORTED").nature());
        assertEquals(EchecHotel.Nature.ERREUR_HOTEL, echec("INTERNAL").nature());
        assertFalse(echec("NOT_FOUND").nature().estUnePanne());
        assertTrue(echec("UNAVAILABLE").nature().estUnePanne());
    }

    @Test
    void unHotelLentEstTropLentEtPasInjoignable() {
        EchecHotel e = echec("lent");                        // 600 ms de latence, deadline de 250 ms
        assertEquals(EchecHotel.Nature.TROP_LENT, e.nature());
        assertTrue(e.nature().estUnePanne());
    }

    @Test
    void unHotelAbsentEstInjoignable() {
        ManagedChannel absent = InProcessChannelBuilder.forName("personne").build();
        try {
            ClientHotel c = new ClientHotel("x", "X", absent, "a", "s", 250, 250);
            EchecHotel e = assertThrows(EchecHotel.class, () -> c.consulter("x"));
            assertEquals(EchecHotel.Nature.INJOIGNABLE, e.nature());
        } finally {
            absent.shutdownNow();
        }
    }
}
