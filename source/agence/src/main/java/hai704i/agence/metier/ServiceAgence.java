package hai704i.agence.metier;

import static hai704i.agence.metier.EchecHotel.Nature.DEMANDE_REFUSEE;
import static hai704i.agence.metier.EchecHotel.Nature.ERREUR_HOTEL;
import static hai704i.agence.metier.EchecHotel.Nature.INTROUVABLE;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Le métier de l'agence : interroger plusieurs hôtels EN PARALLÈLE, rendre chaque résultat dès qu'il
 * arrive, nommer ceux qui échouent. Aucune classe gRPC ni Protobuf.
 */
public class ServiceAgence {

    private static final String SEPARATEUR = "|";

    private final Map<String, PasserelleHotel> hotels = new LinkedHashMap<>();
    private final ExecutorService fils;

    public ServiceAgence(List<PasserelleHotel> hotels, ExecutorService fils) {
        for (PasserelleHotel h : hotels) {
            this.hotels.put(h.code(), h);
        }
        this.fils = fils;
    }

    /** Résultat de l'interrogation d'UN hôtel : une réponse OU un échec. */
    private record ResultatHotel(PasserelleHotel hotel, ReponseRecherche reponse, EchecHotel echec) { }

    /**
     * Interroge tous les hôtels en même temps et passe à {@code ecouteur} chaque offre, et chaque
     * échec, DÈS QUE l'hôtel concerné a répondu, sans attendre le plus lent.
     *
     * <p>Seul le fil APPELANT appelle l'écouteur : les fils des hôtels ne font que calculer. Les
     * envois vers le comparateur sont donc sérialisés (un StreamObserver n'accepte pas deux
     * {@code onNext} simultanés) sans aucun verrou.
     *
     * @param annule consulté régulièrement : s'il devient vrai, on cesse d'écouter ET on annule les
     *               appels aux hôtels encore en cours
     */
    public Bilan rechercher(Sejour sejour, Long prixMaxCentimes, EcouteurRecherche ecouteur, BooleanSupplier annule) {
        CompletionService<ResultatHotel> termines = new ExecutorCompletionService<>(fils);
        List<Future<ResultatHotel>> enCours = new ArrayList<>();
        for (PasserelleHotel h : hotels.values()) {
            enCours.add(termines.submit(() -> interroger(h, sejour, prixMaxCentimes)));
        }
        int recus = 0;
        int repondu = 0;
        try {
            while (recus < hotels.size()) {
                if (annule.getAsBoolean()) {
                    return new Bilan(hotels.size(), repondu, true);
                }
                Future<ResultatHotel> fini = termines.poll(50, TimeUnit.MILLISECONDS);
                if (fini == null) {
                    continue;
                }
                recus++;
                ResultatHotel r = fini.get();
                if (r.echec() != null) {
                    ecouteur.incident(new IncidentHotel(r.hotel().code(), r.hotel().nom(),
                            r.echec().nature(), r.echec().getMessage()));
                    continue;
                }
                repondu++;
                for (OffreHotel o : r.reponse().offres()) {
                    ecouteur.offre(new OffreAgence(r.hotel().code() + SEPARATEUR + o.idOffre(),
                            r.hotel().code(), r.reponse().hotel(), o));
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Bilan(hotels.size(), repondu, true);
        } catch (ExecutionException e) {
            throw new IllegalStateException(e);   // ne devrait pas arriver : interroger() attrape tout
        } finally {
            // Les appels encore en cours sont annulés (interruption : le stub annule l'appel gRPC).
            enCours.forEach(f -> f.cancel(true));
        }
        return new Bilan(hotels.size(), repondu, false);
    }

    /** Interroge UN hôtel ; ne lève jamais : l'échec fait partie du résultat. */
    private static ResultatHotel interroger(PasserelleHotel hotel, Sejour sejour, Long prixMax) {
        try {
            return new ResultatHotel(hotel, hotel.rechercher(sejour, prixMax), null);
        } catch (EchecHotel e) {
            return new ResultatHotel(hotel, null, e);
        } catch (RuntimeException e) {
            return new ResultatHotel(hotel, null, new EchecHotel(ERREUR_HOTEL, e.toString(), e));
        }
    }

    // ------------------------------------------------------------ consulter, photo, réserver

    public OffreAgence consulter(String idOffre) {
        Cible c = cible(idOffre);
        ReponseConsultation r = appeler(c.hotel(), () -> c.hotel().consulter(c.idHotel()));
        return new OffreAgence(idOffre, c.hotel().code(), r.hotel(), r.offre());
    }

    public Photo photo(String idOffre) {
        Cible c = cible(idOffre);
        return appeler(c.hotel(), () -> c.hotel().photo(c.idHotel()));
    }

    /**
     * Transmet la demande à l'hôtel avec LA MÊME clé d'idempotence que celle du comparateur : la clé
     * voyage du comparateur jusqu'à la base de l'hôtel, donc un rejeu depuis le comparateur est
     * reconnu par l'hôtel.
     */
    public ReservationAgence reserver(String cle, String idOffre, String nom, String prenom) {
        Cible c = cible(idOffre);
        ReservationFaite r = appeler(c.hotel(), () -> c.hotel().reserver(cle, c.idHotel(), nom, prenom));
        return new ReservationAgence(r.reference(), r.rejeu(), r.prixSejourCentimes(), idOffre, c.hotel().nom());
    }

    /** Appelle l'hôtel ; en cas d'échec, ajoute son NOM au message (le comparateur doit savoir lequel). */
    private static <T> T appeler(PasserelleHotel hotel, Supplier<T> appel) {
        try {
            return appel.get();
        } catch (EchecHotel e) {
            throw new EchecHotel(e.nature(), hotel.nom() + " : " + e.getMessage(), e);
        }
    }

    private record Cible(PasserelleHotel hotel, String idHotel) { }

    /** « peyrou|P-102/... » -> (hôtel peyrou, « P-102/... »). */
    private Cible cible(String idOffre) {
        int i = idOffre == null ? -1 : idOffre.indexOf(SEPARATEUR);
        if (i <= 0 || i == idOffre.length() - 1) {
            throw new EchecHotel(DEMANDE_REFUSEE, "identifiant d'offre illisible : '" + idOffre + "'");
        }
        PasserelleHotel h = hotels.get(idOffre.substring(0, i));
        if (h == null) {
            throw new EchecHotel(INTROUVABLE, "aucun hôtel '" + idOffre.substring(0, i) + "' chez cette agence");
        }
        return new Cible(h, idOffre.substring(i + 1));
    }
}
