package hai704i.hotel.serveur.grpc;

import hai704i.hotel.contrat.v1.ConsulterReponse;
import hai704i.hotel.contrat.v1.ConsulterRequete;
import hai704i.hotel.contrat.v1.HotelGrpc;
import hai704i.hotel.contrat.v1.ObtenirPhotoReponse;
import hai704i.hotel.contrat.v1.ObtenirPhotoRequete;
import hai704i.hotel.contrat.v1.RechercherReponse;
import hai704i.hotel.contrat.v1.RechercherRequete;
import hai704i.hotel.contrat.v1.ReserverReponse;
import hai704i.hotel.contrat.v1.ReserverRequete;
import hai704i.hotel.serveur.service.RefusMetier;
import hai704i.hotel.serveur.service.ServiceHotel;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.ServerCallStreamObserver;
import io.grpc.stub.StreamObserver;
import java.time.Duration;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * La couche d'accès gRPC de l'hôtel (l'équivalent du contrôleur REST du TP 3).
 *
 * <p>Elle hérite de la classe ENGENDRÉE {@code HotelImplBase} ; parce que c'est un bean Spring, le
 * démarreur gRPC l'enregistre tout seul dans le serveur. Son travail : traduire un message en appel
 * du service métier, et le résultat (ou le refus) en réponse gRPC.
 *
 * <p>Règle tenue partout : chaque appel se termine par EXACTEMENT UN événement terminal,
 * {@code onCompleted()} ou {@code onError(...)}, jamais les deux.
 */
@Service
public class ServiceHotelGrpc extends HotelGrpc.HotelImplBase {

    private static final Logger JOURNAL = LoggerFactory.getLogger(ServiceHotelGrpc.class);

    private final ServiceHotel service;
    /** Pause avant chaque réponse : fabrique un hôtel lent pour les scénarios de panne. */
    private final Duration latence;

    public ServiceHotelGrpc(ServiceHotel service, @Value("${hotel.latence:0ms}") Duration latence) {
        this.service = service;
        this.latence = latence;
    }

    @Override
    public void rechercher(RechercherRequete r, StreamObserver<RechercherReponse> reponse) {
        repondre(reponse, () -> {
            // hasXxx() : le champ a-t-il été POSÉ par l'appelant ? C'est ce que permet « optional ».
            Long plafond = r.hasPrixMaxCentimes() ? r.getPrixMaxCentimes() : null;
            ServiceHotel.ResultatRecherche res = service.rechercher(ContexteAppel.identite(),
                    r.getSejour().getDateArrivee(), r.getSejour().getDateDepart(),
                    r.getSejour().getNbPersonnes(), plafond);
            return RechercherReponse.newBuilder()
                    .setHotel(Conversions.versMessage(res.hotel()))
                    .addAllOffres(res.offres().stream().map(Conversions::versMessage).toList())
                    .build();
        });
    }

    @Override
    public void consulter(ConsulterRequete r, StreamObserver<ConsulterReponse> reponse) {
        repondre(reponse, () -> {
            ServiceHotel.DetailOffre d = service.consulter(ContexteAppel.identite(), r.getIdOffre());
            return ConsulterReponse.newBuilder()
                    .setHotel(Conversions.versMessage(d.hotel()))
                    .setOffre(Conversions.versMessage(d.offre()))
                    .build();
        });
    }

    @Override
    public void obtenirPhoto(ObtenirPhotoRequete r, StreamObserver<ObtenirPhotoReponse> reponse) {
        repondre(reponse, () -> Conversions.versMessage(service.photo(ContexteAppel.identite(), r.getIdOffre())));
    }

    @Override
    public void reserver(ReserverRequete r, StreamObserver<ReserverReponse> reponse) {
        repondre(reponse, () -> {
            ServiceHotel.Confirmation c = service.reserver(ContexteAppel.identite(), r.getCleIdempotence(),
                    r.getIdOffre(), r.getClient().getNom(), r.getClient().getPrenom());
            if (c.rejeu()) {
                JOURNAL.info("réservation REJOUÉE (clé déjà connue) : {}", c.reservation().reference());
            }
            return ReserverReponse.newBuilder()
                    .setReference(c.reservation().reference())
                    .setRejeu(c.rejeu())
                    .setIdOffre(r.getIdOffre())
                    .setPrixSejourCentimes(c.reservation().prixSejourCentimes())
                    .build();
        });
    }

    // ------------------------------------------------------------- commun

    /**
     * Calcule la réponse, PUIS l'envoie. Le calcul peut échouer ; l'envoi n'est fait qu'une fois
     * le résultat connu. Ainsi onError et onCompleted ne se suivent jamais.
     *
     * <p>La latence simulée vient APRÈS le calcul : pour une réservation, le travail est fait (et
     * enregistré) quand la réponse part en retard. Si la deadline de l'agence expire entre-temps,
     * l'agence ne sait pas si la réservation a eu lieu : c'est exactement le cas qui exige le rejeu.
     */
    private <T> void repondre(StreamObserver<T> reponse, Supplier<T> calcul) {
        if (reponse instanceof ServerCallStreamObserver<?> flux) {
            flux.setOnCancelHandler(() -> JOURNAL.info("appel annulé par le client (deadline expirée ou client parti)"));
        }
        T resultat = null;
        StatusRuntimeException refus = null;
        try {
            resultat = calcul.get();
        } catch (RuntimeException e) {
            refus = versStatut(e);
        }
        pause();
        if (reponse instanceof ServerCallStreamObserver<?> flux && flux.isCancelled()) {
            JOURNAL.info("réponse abandonnée : le client n'attend plus");
            return;
        }
        if (refus != null) {
            reponse.onError(refus);
            return;
        }
        reponse.onNext(resultat);
        reponse.onCompleted();
    }

    /** Le refus métier devient un statut CHOISI ; tout le reste devient INTERNAL. */
    static StatusRuntimeException versStatut(RuntimeException e) {
        if (e instanceof RefusMetier refus) {
            Status statut = switch (refus.nature()) {
                case NON_AUTHENTIFIE -> Status.UNAUTHENTICATED;
                case NON_AUTORISE -> Status.PERMISSION_DENIED;
                case DEMANDE_INVALIDE, CLE_REUTILISEE -> Status.INVALID_ARGUMENT;
                case INTROUVABLE -> Status.NOT_FOUND;
                case CHAMBRE_PRISE -> Status.ABORTED;
            };
            return statut.withDescription(refus.getMessage()).asRuntimeException();
        }
        // Une erreur imprévue : on la journalise ICI et on ne la décrit pas au client
        // (ni trace, ni message interne).
        JOURNAL.error("erreur imprévue", e);
        return Status.INTERNAL.withDescription("erreur interne de l'hôtel").asRuntimeException();
    }

    private void pause() {
        if (latence.isZero()) {
            return;
        }
        try {
            Thread.sleep(latence.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
