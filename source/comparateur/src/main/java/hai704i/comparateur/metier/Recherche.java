package hai704i.comparateur.metier;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Une recherche EN COURS : interroge toutes les agences en même temps (un fil par agence), publie chaque
 * résultat dès qu'il arrive, puis le classement final. Se laisse annuler.
 *
 * <p>Les fils des agences ne font que RECEVOIR ; tout ce qui sort vers l'interface passe par UN seul fil
 * de publication, donc l'écouteur n'est jamais appelé deux fois en même temps.
 */
public final class Recherche {

    private static final Comparator<Offre> PAR_PRIX = Comparator.comparingLong(Offre::prixCentimes)
            .thenComparing(Offre::hotel).thenComparing(Offre::agence);

    private final Annulation annulation = new Annulation();
    private final CountDownLatch fin = new CountDownLatch(1);
    private final ExecutorService publication = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "publication-recherche");
        t.setDaemon(true);
        return t;
    });
    private final List<Offre> offres = Collections.synchronizedList(new ArrayList<>());
    private final AtomicInteger restantes;
    private final EcouteurRecherche ecouteur;
    private volatile List<Offre> classement = List.of();

    Recherche(List<PasserelleAgence> agences, Sejour sejour, Long prixMax, EcouteurRecherche ecouteur) {
        this.ecouteur = ecouteur;
        this.restantes = new AtomicInteger(agences.size());
        if (agences.isEmpty()) {
            terminer();
            return;
        }
        for (PasserelleAgence agence : agences) {
            Thread t = new Thread(() -> interroger(agence, sejour, prixMax), "recherche-" + agence.nom());
            t.setDaemon(true);
            t.start();
        }
    }

    private void interroger(PasserelleAgence agence, Sejour sejour, Long prixMax) {
        try {
            agence.rechercher(sejour, prixMax, new EcouteurAgence() {
                @Override
                public void offre(Offre o) {
                    offres.add(o);
                    publier(() -> ecouteur.offre(o));
                }

                @Override
                public void hotelEnEchec(Incident i) {
                    publier(() -> ecouteur.incident(i));
                }

                @Override
                public void bilan(int interroges, int ayantRepondu) {
                    // le bilan par agence n'est pas montré : les incidents nomment déjà ceux qui manquent
                }
            }, annulation);
        } catch (EchecAgence e) {
            if (!annulation.estAnnulee()) {
                publier(() -> ecouteur.incident(incidentAgence(agence, e)));
            }
        } catch (RuntimeException e) {
            publier(() -> ecouteur.incident(new Incident(agence.nom(), null, Incident.Cause.AGENCE_ERREUR, e.toString())));
        } finally {
            if (restantes.decrementAndGet() == 0) {
                terminer();
            }
        }
    }

    private static Incident incidentAgence(PasserelleAgence agence, EchecAgence e) {
        Incident.Cause cause = switch (e.nature()) {
            case INDISPONIBLE -> Incident.Cause.AGENCE_INJOIGNABLE;
            case TROP_LENT -> Incident.Cause.AGENCE_TROP_LENTE;
            default -> Incident.Cause.AGENCE_ERREUR;
        };
        return new Incident(agence.nom(), null, cause, e.getMessage());
    }

    private void terminer() {
        List<Offre> tri = new ArrayList<>(offres);
        tri.sort(PAR_PRIX);
        classement = List.copyOf(tri);
        boolean annulee = annulation.estAnnulee();
        publier(() -> ecouteur.fin(classement, annulee));
        publication.execute(fin::countDown);       // APRÈS fin() : attendre() ne rend la main qu'ensuite
        publication.shutdown();
    }

    private void publier(Runnable evenement) {
        publication.execute(() -> {
            try {
                evenement.run();
            } catch (RuntimeException e) {
                // un écouteur fautif ne doit pas arrêter la recherche
                e.printStackTrace();
            }
        });
    }

    /** Abandonne : les agences cessent d'envoyer (l'appel gRPC est annulé) et le classement partiel est rendu. */
    public void annuler() {
        annulation.annuler();
    }

    /** Bloque jusqu'à la fin (toutes les agences ont fini ou ont échoué, ou annulation). */
    public void attendre() throws InterruptedException {
        fin.await();
    }

    public boolean attendre(long duree, TimeUnit unite) throws InterruptedException {
        return fin.await(duree, unite);
    }

    public List<Offre> classement() {
        return classement;
    }
}
