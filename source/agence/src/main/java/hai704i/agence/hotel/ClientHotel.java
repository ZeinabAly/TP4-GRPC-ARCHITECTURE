package hai704i.agence.hotel;

import hai704i.agence.metier.EchecHotel;
import hai704i.agence.metier.InfoHotel;
import hai704i.agence.metier.OffreHotel;
import hai704i.agence.metier.PasserelleHotel;
import hai704i.agence.metier.Photo;
import hai704i.agence.metier.ReponseConsultation;
import hai704i.agence.metier.ReponseRecherche;
import hai704i.agence.metier.ReservationFaite;
import hai704i.agence.metier.Sejour;
import hai704i.hotel.contrat.v1.ConsulterRequete;
import hai704i.hotel.contrat.v1.HotelGrpc;
import hai704i.hotel.contrat.v1.ObtenirPhotoRequete;
import hai704i.hotel.contrat.v1.Offre;
import hai704i.hotel.contrat.v1.Personne;
import hai704i.hotel.contrat.v1.RechercherReponse;
import hai704i.hotel.contrat.v1.RechercherRequete;
import hai704i.hotel.contrat.v1.ReserverRequete;
import io.grpc.Channel;
import io.grpc.ClientInterceptors;
import io.grpc.Metadata;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.MetadataUtils;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * LA couche cliente gRPC de l'agence : tout ce qui touche à gRPC côté « agence -> hôtel » est ici
 * (stubs, métadonnées, deadlines, statuts). Le métier ({@code ServiceAgence}) ne voit que
 * l'interface {@link PasserelleHotel} et l'exception {@link EchecHotel}.
 *
 * <p>Le canal est reçu DÉJÀ construit : il est créé UNE fois par hôtel au démarrage et fermé à
 * l'arrêt (voir ConnexionsHotels). Les stubs, eux, sont légers et immuables : on en fabrique un par
 * appel, parce que la DEADLINE est portée par le stub.
 */
public class ClientHotel implements PasserelleHotel {

    /** Clés de métadonnées : définies par l'hôtel (voir tableau de l'étape A1), pas dans le .proto. */
    static final Metadata.Key<String> AGENCE_ID =
            Metadata.Key.of("x-agence-id", Metadata.ASCII_STRING_MARSHALLER);
    static final Metadata.Key<String> AGENCE_SECRET =
            Metadata.Key.of("x-agence-secret", Metadata.ASCII_STRING_MARSHALLER);

    private final String code;
    private final String nom;
    private final Channel canal;
    private final String agenceId;
    private final String agenceSecret;
    private final long delaiMs;
    private final long delaiReservationMs;

    public ClientHotel(String code, String nom, Channel canal, String agenceId, String agenceSecret,
                       long delaiMs, long delaiReservationMs) {
        this.code = code;
        this.nom = nom;
        this.canal = canal;
        this.agenceId = agenceId;
        this.agenceSecret = agenceSecret;
        this.delaiMs = delaiMs;
        this.delaiReservationMs = delaiReservationMs;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String nom() {
        return nom;
    }

    /** Un stub bloquant qui joint l'identité de l'agence à l'appel et porte SA deadline. */
    private HotelGrpc.HotelBlockingStub stub(long delai) {
        Metadata entetes = new Metadata();
        entetes.put(AGENCE_ID, agenceId);
        entetes.put(AGENCE_SECRET, agenceSecret);
        return HotelGrpc.newBlockingStub(
                        ClientInterceptors.intercept(canal, MetadataUtils.newAttachHeadersInterceptor(entetes)))
                .withDeadlineAfter(delai, TimeUnit.MILLISECONDS);
    }

    // ------------------------------------------------------------ appels

    @Override
    public ReponseRecherche rechercher(Sejour sejour, Long prixMaxCentimes) {
        RechercherRequete.Builder b = RechercherRequete.newBuilder().setSejour(
                hai704i.hotel.contrat.v1.Sejour.newBuilder()
                        .setDateArrivee(sejour.arrivee()).setDateDepart(sejour.depart())
                        .setNbPersonnes(sejour.personnes()));
        if (prixMaxCentimes != null) {
            b.setPrixMaxCentimes(prixMaxCentimes);       // posé SEULEMENT s'il existe (présence explicite)
        }
        RechercherReponse r = appeler(() -> stub(delaiMs).rechercher(b.build()));
        InfoHotel info = info(r.getHotel());
        List<OffreHotel> offres = r.getOffresList().stream().map(ClientHotel::offre).toList();
        return new ReponseRecherche(info, offres);
    }

    @Override
    public ReponseConsultation consulter(String idOffreHotel) {
        var r = appeler(() -> stub(delaiMs).consulter(ConsulterRequete.newBuilder().setIdOffre(idOffreHotel).build()));
        return new ReponseConsultation(info(r.getHotel()), offre(r.getOffre()));
    }

    @Override
    public Photo photo(String idOffreHotel) {
        var r = appeler(() -> stub(delaiMs).obtenirPhoto(ObtenirPhotoRequete.newBuilder().setIdOffre(idOffreHotel).build()));
        return new Photo(r.getContenu().toByteArray(), r.getTypeMedia());
    }

    @Override
    public ReservationFaite reserver(String cle, String idOffreHotel, String nom, String prenom) {
        ReserverRequete demande = ReserverRequete.newBuilder()
                .setCleIdempotence(cle)
                .setIdOffre(idOffreHotel)
                .setClient(Personne.newBuilder().setNom(nom).setPrenom(prenom))
                .build();
        var r = appeler(() -> stub(delaiReservationMs).reserver(demande));
        return new ReservationFaite(r.getReference(), r.getRejeu(), r.getPrixSejourCentimes());
    }

    // ------------------------------------------------------------ commun

    private <T> T appeler(Supplier<T> appel) {
        try {
            return appel.get();
        } catch (StatusRuntimeException e) {
            throw traduire(e);
        }
    }

    /**
     * Le statut gRPC devient un échec dans le VOCABULAIRE DE L'AGENCE. Un refus métier n'est pas une
     * panne, et un hôtel injoignable (UNAVAILABLE) n'est pas un hôtel lent (DEADLINE_EXCEEDED).
     */
    static EchecHotel traduire(StatusRuntimeException e) {
        Status s = e.getStatus();
        String description = s.getDescription();
        return switch (s.getCode()) {
            case UNAVAILABLE -> new EchecHotel(EchecHotel.Nature.INJOIGNABLE, "hôtel injoignable", e);
            case DEADLINE_EXCEEDED -> new EchecHotel(EchecHotel.Nature.TROP_LENT, "pas de réponse dans le délai", e);
            case UNAUTHENTICATED -> new EchecHotel(EchecHotel.Nature.IDENTITE_REFUSEE,
                    "identité de l'agence refusée par l'hôtel", e);
            case PERMISSION_DENIED -> new EchecHotel(EchecHotel.Nature.NON_AUTORISEE,
                    description == null ? "opération non autorisée" : description, e);
            case INVALID_ARGUMENT -> new EchecHotel(EchecHotel.Nature.DEMANDE_REFUSEE,
                    description == null ? "demande refusée" : description, e);
            case NOT_FOUND -> new EchecHotel(EchecHotel.Nature.INTROUVABLE,
                    description == null ? "introuvable" : description, e);
            case ABORTED -> new EchecHotel(EchecHotel.Nature.CHAMBRE_PRISE,
                    description == null ? "chambre prise" : description, e);
            default -> new EchecHotel(EchecHotel.Nature.ERREUR_HOTEL,
                    "erreur de l'hôtel (" + s.getCode() + ")", e);
        };
    }

    // ------------------------------------------------------------ conversions messages -> métier

    private static InfoHotel info(hai704i.hotel.contrat.v1.InfoHotel h) {
        var a = h.getAdresse();
        return new InfoHotel(h.getNom(), h.getEtoiles(), a.getVille(),
                (a.getNumero() + " " + a.getRue() + ", " + a.getVille() + ", " + a.getPays()).strip());
    }

    private static OffreHotel offre(Offre o) {
        var s = o.getSejour();
        return new OffreHotel(o.getIdOffre(), o.getTypeChambre(), o.getNbLits(),
                new Sejour(s.getDateArrivee(), s.getDateDepart(), s.getNbPersonnes()),
                o.getNuits(), o.getPrixSejourCentimes(), o.getPhotoDisponible());
    }
}
