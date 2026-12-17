package hai704i.agence.grpc;

import hai704i.agence.contrat.v1.AgenceGrpc;
import hai704i.agence.contrat.v1.ConsulterReponse;
import hai704i.agence.contrat.v1.ConsulterRequete;
import hai704i.agence.contrat.v1.EvenementRecherche;
import hai704i.agence.contrat.v1.ObtenirPhotoReponse;
import hai704i.agence.contrat.v1.ObtenirPhotoRequete;
import hai704i.agence.contrat.v1.RechercherRequete;
import hai704i.agence.contrat.v1.ReserverReponse;
import hai704i.agence.contrat.v1.ReserverRequete;
import hai704i.agence.metier.Bilan;
import hai704i.agence.metier.EchecHotel;
import hai704i.agence.metier.EcouteurRecherche;
import hai704i.agence.metier.IncidentHotel;
import hai704i.agence.metier.ServiceAgence;
import hai704i.agence.metier.Sejour;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.ServerCallStreamObserver;
import io.grpc.stub.StreamObserver;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * L'agence en tant que SERVEUR gRPC, pour le comparateur. Elle hérite de la classe engendrée
 * {@code AgenceImplBase} ; Spring l'enregistre tout seul.
 *
 * <p>La recherche est un FLUX SERVEUR : chaque offre part vers le comparateur dès que l'hôtel qui la
 * propose a répondu. Les unaires suivent la règle de l'hôtel : un seul événement terminal par appel.
 */
@Service
public class ServiceAgenceGrpc extends AgenceGrpc.AgenceImplBase {

    private static final Logger JOURNAL = LoggerFactory.getLogger(ServiceAgenceGrpc.class);

    private final ServiceAgence service;

    public ServiceAgenceGrpc(ServiceAgence service) {
        this.service = service;
    }

    // ---------------------------------------------------------- flux serveur

    @Override
    public void rechercher(RechercherRequete r, StreamObserver<EvenementRecherche> reponse) {
        ServerCallStreamObserver<EvenementRecherche> flux = (ServerCallStreamObserver<EvenementRecherche>) reponse;
        flux.setOnCancelHandler(() -> JOURNAL.info("Rechercher : annulé par le comparateur"));

        Sejour sejour = new Sejour(r.getSejour().getDateArrivee(), r.getSejour().getDateDepart(),
                r.getSejour().getNbPersonnes());
        Long plafond = r.hasPrixMaxCentimes() ? r.getPrixMaxCentimes() : null;
        int[] envoyes = {0};
        Bilan bilan;
        try {
            // Le fil de CET appel est le seul à appeler l'écouteur : les onNext ne se chevauchent jamais.
            bilan = service.rechercher(sejour, plafond, new EcouteurRecherche() {
                @Override
                public void offre(hai704i.agence.metier.OffreAgence o) {
                    envoyes[0]++;
                    flux.onNext(Conversions.evenement(o));
                }

                @Override
                public void incident(IncidentHotel i) {
                    JOURNAL.warn("hôtel {} en échec : {} ({})", i.codeHotel(), i.cause(), i.detail());
                    flux.onNext(Conversions.evenement(i));
                }
            }, flux::isCancelled);
        } catch (RuntimeException e) {
            JOURNAL.error("erreur imprévue pendant la recherche", e);
            reponse.onError(Status.INTERNAL.withDescription("erreur interne de l'agence").asRuntimeException());
            return;
        }
        if (bilan.annule()) {
            // Le comparateur est parti (deadline ou annulation) : l'appel est déjà terminé de son côté,
            // on s'arrête SANS événement terminal ; ServiceAgence a annulé les appels aux hôtels.
            JOURNAL.info("Rechercher : arrêt après {} offre(s), comparateur parti", envoyes[0]);
            return;
        }
        flux.onNext(Conversions.evenement(bilan));
        flux.onCompleted();
        JOURNAL.info("Rechercher : {} offre(s), {}/{} hôtel(s) ont répondu", envoyes[0],
                bilan.ayantRepondu(), bilan.interroges());
    }

    // --------------------------------------------------------------- unaires

    @Override
    public void consulter(ConsulterRequete r, StreamObserver<ConsulterReponse> reponse) {
        repondre(reponse, () -> ConsulterReponse.newBuilder()
                .setOffre(Conversions.versMessage(service.consulter(r.getIdOffre()))).build());
    }

    @Override
    public void obtenirPhoto(ObtenirPhotoRequete r, StreamObserver<ObtenirPhotoReponse> reponse) {
        repondre(reponse, () -> Conversions.versMessage(service.photo(r.getIdOffre())));
    }

    @Override
    public void reserver(ReserverRequete r, StreamObserver<ReserverReponse> reponse) {
        repondre(reponse, () -> {
            var res = service.reserver(r.getCleIdempotence(), r.getIdOffre(),
                    r.getClient().getNom(), r.getClient().getPrenom());
            return ReserverReponse.newBuilder()
                    .setReference(res.reference())
                    .setRejeu(res.rejeu())
                    .setIdOffre(res.idOffre())
                    .setPrixSejourCentimes(res.prixSejourCentimes())
                    .setNomHotel(res.nomHotel())
                    .build();
        });
    }

    /** Calcule, PUIS envoie : onError et onCompleted ne se suivent jamais. */
    private static <T> void repondre(StreamObserver<T> reponse, Supplier<T> calcul) {
        T resultat;
        try {
            resultat = calcul.get();
        } catch (RuntimeException e) {
            reponse.onError(versStatut(e));
            return;
        }
        reponse.onNext(resultat);
        reponse.onCompleted();
    }

    /**
     * L'échec d'un hôtel devient un statut POUR LE COMPARATEUR. Les refus métier passent tels quels ;
     * une identité refusée par l'hôtel n'est pas celle du comparateur (qui n'a rien fait de mal) : c'est
     * l'agence qui est mal configurée, donc FAILED_PRECONDITION, et surtout pas UNAUTHENTICATED.
     */
    static StatusRuntimeException versStatut(RuntimeException e) {
        if (e instanceof EchecHotel echec) {
            Status statut = switch (echec.nature()) {
                case INJOIGNABLE -> Status.UNAVAILABLE;
                case TROP_LENT -> Status.DEADLINE_EXCEEDED;
                case IDENTITE_REFUSEE -> Status.FAILED_PRECONDITION;
                case NON_AUTORISEE -> Status.PERMISSION_DENIED;
                case DEMANDE_REFUSEE -> Status.INVALID_ARGUMENT;
                case INTROUVABLE -> Status.NOT_FOUND;
                case CHAMBRE_PRISE -> Status.ABORTED;
                case ERREUR_HOTEL -> Status.INTERNAL;
            };
            return statut.withDescription(echec.getMessage()).asRuntimeException();
        }
        JOURNAL.error("erreur imprévue", e);
        return Status.INTERNAL.withDescription("erreur interne de l'agence").asRuntimeException();
    }
}
