package hai704i.comparateur.client;

import hai704i.agence.contrat.v1.AgenceGrpc;
import hai704i.agence.contrat.v1.CauseEchec;
import hai704i.agence.contrat.v1.ConsulterRequete;
import hai704i.agence.contrat.v1.EvenementRecherche;
import hai704i.agence.contrat.v1.HotelEnEchec;
import hai704i.agence.contrat.v1.ObtenirPhotoRequete;
import hai704i.agence.contrat.v1.OffreAgence;
import hai704i.agence.contrat.v1.Personne;
import hai704i.agence.contrat.v1.RechercherRequete;
import hai704i.agence.contrat.v1.ReserverRequete;
import hai704i.comparateur.metier.Annulation;
import hai704i.comparateur.metier.Confirmation;
import hai704i.comparateur.metier.EcouteurAgence;
import hai704i.comparateur.metier.EchecAgence;
import hai704i.comparateur.metier.Incident;
import hai704i.comparateur.metier.Offre;
import hai704i.comparateur.metier.PasserelleAgence;
import hai704i.comparateur.metier.Photo;
import hai704i.comparateur.metier.Sejour;
import io.grpc.Channel;
import io.grpc.Context;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import java.util.Iterator;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * LA couche cliente gRPC du comparateur : tout ce qui touche à gRPC (stubs, deadlines, flux, statuts)
 * est ici, et seulement ici. La CLI et la fenêtre n'importent rien de io.grpc ni de contrat.v1.
 *
 * <p>Le canal est reçu DÉJÀ construit : un canal par agence, créé une fois au démarrage (voir
 * Application) et fermé à l'arrêt. Les stubs, légers, sont fabriqués par appel parce que la
 * DEADLINE est portée par le stub.
 */
public class ClientAgence implements PasserelleAgence {

    private final String nom;
    private final Channel canal;
    private final long delaiMs;
    private final long delaiRechercheMs;
    private final long delaiReservationMs;

    public ClientAgence(String nom, Channel canal, long delaiMs, long delaiRechercheMs, long delaiReservationMs) {
        this.nom = nom;
        this.canal = canal;
        this.delaiMs = delaiMs;
        this.delaiRechercheMs = delaiRechercheMs;
        this.delaiReservationMs = delaiReservationMs;
    }

    @Override
    public String nom() {
        return nom;
    }

    private AgenceGrpc.AgenceBlockingStub stub(long delai) {
        return AgenceGrpc.newBlockingStub(canal).withDeadlineAfter(delai, TimeUnit.MILLISECONDS);
    }

    // ---------------------------------------------------------- flux serveur

    /**
     * Lit le flux de l'agence : chaque offre est passée à l'écouteur DÈS QU'ELLE ARRIVE.
     *
     * <p>L'appel est lancé dans un contexte ANNULABLE : annuler ce contexte interrompt l'appel côté
     * comparateur ET prévient l'agence (qui cesse alors d'envoyer et d'attendre ses hôtels).
     */
    @Override
    public void rechercher(Sejour sejour, Long prixMaxCentimes, EcouteurAgence ecouteur, Annulation annulation) {
        RechercherRequete.Builder requete = RechercherRequete.newBuilder().setSejour(
                hai704i.agence.contrat.v1.Sejour.newBuilder()
                        .setDateArrivee(sejour.arrivee()).setDateDepart(sejour.depart())
                        .setNbPersonnes(sejour.personnes()));
        if (prixMaxCentimes != null) {
            requete.setPrixMaxCentimes(prixMaxCentimes);        // posé seulement s'il existe
        }
        Context.CancellableContext contexte = Context.current().withCancellation();
        annulation.surAnnulation(() -> contexte.cancel(null));
        try {
            contexte.call(() -> {
                Iterator<EvenementRecherche> flux = stub(delaiRechercheMs).rechercher(requete.build());
                while (flux.hasNext() && !annulation.estAnnulee()) {
                    EvenementRecherche evenement = flux.next();
                    switch (evenement.getEvenementCase()) {
                        case OFFRE -> ecouteur.offre(offre(evenement.getOffre()));
                        case ECHEC -> ecouteur.hotelEnEchec(incident(evenement.getEchec()));
                        case BILAN -> ecouteur.bilan(evenement.getBilan().getHotelsInterroges(),
                                evenement.getBilan().getHotelsAyantRepondu());
                        default -> { }
                    }
                }
                return null;
            });
        } catch (StatusRuntimeException e) {
            if (!annulation.estAnnulee()) {
                throw traduire(e);
            }
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new EchecAgence(EchecAgence.Nature.ERREUR, e.toString(), e);
        } finally {
            contexte.cancel(null);                               // sans effet si l'appel est déjà fini
        }
    }

    // --------------------------------------------------------------- unaires

    @Override
    public Offre consulter(String idOffre) {
        return offre(appeler(() -> stub(delaiMs).consulter(ConsulterRequete.newBuilder().setIdOffre(idOffre).build())
                .getOffre()));
    }

    @Override
    public Photo photo(String idOffre) {
        var r = appeler(() -> stub(delaiMs).obtenirPhoto(ObtenirPhotoRequete.newBuilder().setIdOffre(idOffre).build()));
        return new Photo(r.getContenu().toByteArray(), r.getTypeMedia());
    }

    @Override
    public Confirmation reserver(String cle, String idOffre, String nomClient, String prenom) {
        ReserverRequete demande = ReserverRequete.newBuilder()
                .setCleIdempotence(cle)                          // la clé choisie par le comparateur, telle quelle
                .setIdOffre(idOffre)
                .setClient(Personne.newBuilder().setNom(nomClient).setPrenom(prenom))
                .build();
        var r = appeler(() -> stub(delaiReservationMs).reserver(demande));
        return new Confirmation(r.getReference(), r.getRejeu(), r.getPrixSejourCentimes(), r.getNomHotel(), nom);
    }

    // ------------------------------------------------------------- commun

    private static <T> T appeler(Supplier<T> appel) {
        try {
            return appel.get();
        } catch (StatusRuntimeException e) {
            throw traduire(e);
        }
    }

    /**
     * Le statut gRPC devient un échec dans le vocabulaire du comparateur.
     *
     * <p>UNAVAILABLE et DEADLINE_EXCEEDED peuvent venir de DEUX endroits : de NOTRE canal (l'agence est
     * arrêtée ou lente) ou de l'AGENCE qui relaie l'échec d'un hôtel (dans ce cas elle a joint une
     * description : « Hotel Lent : pas de réponse dans le délai »). Un échec de notre propre canal n'a
     * pas de description écrite par l'agence : on le reconnaît à sa cause, ou à son texte standard.
     */
    static EchecAgence traduire(StatusRuntimeException e) {
        Status s = e.getStatus();
        String description = s.getDescription();
        boolean denotreCote = s.getCause() != null || description == null
                || description.startsWith("io exception") || description.startsWith("deadline exceeded")
                || description.startsWith("ClientCall started after CallOptions deadline");
        return switch (s.getCode()) {
            case UNAVAILABLE -> new EchecAgence(EchecAgence.Nature.INDISPONIBLE,
                    denotreCote ? "agence injoignable" : description, e);
            case DEADLINE_EXCEEDED -> new EchecAgence(EchecAgence.Nature.TROP_LENT,
                    denotreCote ? "l'agence n'a pas répondu dans le délai" : description, e);
            case INVALID_ARGUMENT -> new EchecAgence(EchecAgence.Nature.DEMANDE_INVALIDE, description, e);
            case NOT_FOUND -> new EchecAgence(EchecAgence.Nature.INTROUVABLE, description, e);
            case ABORTED -> new EchecAgence(EchecAgence.Nature.CHAMBRE_PRISE, description, e);
            case PERMISSION_DENIED -> new EchecAgence(EchecAgence.Nature.NON_AUTORISEE, description, e);
            case FAILED_PRECONDITION -> new EchecAgence(EchecAgence.Nature.AGENCE_MAL_CONFIGUREE, description, e);
            default -> new EchecAgence(EchecAgence.Nature.ERREUR,
                    description == null ? s.getCode().toString() : description, e);
        };
    }

    // ------------------------------------------------- conversions messages -> métier

    private Offre offre(OffreAgence o) {
        return new Offre(nom, o.getIdOffre(), o.getNomHotel(), o.getEtoiles(), o.getVille(), o.getAdresse(),
                o.getTypeChambre(), o.getNbLits(), o.getNuits(), o.getPrixSejourCentimes(), o.getPhotoDisponible());
    }

    private Incident incident(HotelEnEchec h) {
        Incident.Cause cause = switch (h.getCause()) {
            case CAUSE_INJOIGNABLE -> Incident.Cause.HOTEL_INJOIGNABLE;
            case CAUSE_TROP_LENT -> Incident.Cause.HOTEL_TROP_LENT;
            case CAUSE_IDENTITE_REFUSEE -> Incident.Cause.HOTEL_IDENTITE_REFUSEE;
            case CAUSE_NON_AUTORISEE -> Incident.Cause.HOTEL_NON_AUTORISE;
            default -> Incident.Cause.HOTEL_ERREUR;
        };
        return new Incident(nom, h.getNomHotel(), cause, h.getDetail());
    }
}
