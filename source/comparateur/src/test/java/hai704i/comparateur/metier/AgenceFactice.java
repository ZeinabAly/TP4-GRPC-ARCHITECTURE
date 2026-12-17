package hai704i.comparateur.metier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Une fausse agence, pour tester le métier du comparateur (et dessiner la fenêtre) sans réseau :
 * des offres, des incidents d'hôtels, une panne d'agence, une barrière pour la rendre lente.
 * Elle imite aussi l'hôtel : une même clé de réservation rend la même référence (rejeu).
 */
public class AgenceFactice implements PasserelleAgence {

    public final String nom;
    public final List<Offre> offres = new ArrayList<>();
    public final List<Incident> incidents = new ArrayList<>();
    /** Si non nul : l'agence ne répond qu'après ce signal (une agence LENTE). */
    public CountDownLatch barriere;
    /** Si non nul : l'agence échoue à la recherche (agence absente). */
    public EchecAgence panneRecherche;
    /** Si non nul : la réservation échoue (une fois consommé, elle réussit : réseau rétabli). */
    public EchecAgence panneReservation;
    public final AtomicBoolean interrompue = new AtomicBoolean();
    public final AtomicInteger reservationsReelles = new AtomicInteger();
    public final Map<String, Confirmation> parCle = new HashMap<>();

    public AgenceFactice(String nom) {
        this.nom = nom;
    }

    public AgenceFactice avecOffre(String id, String hotel, long prixCentimes) {
        offres.add(new Offre(nom, id, hotel, 3, "Montpellier", "1 Rue X, Montpellier, France", "Double", 2, 3,
                prixCentimes, true));
        return this;
    }

    @Override
    public String nom() {
        return nom;
    }

    @Override
    public void rechercher(Sejour sejour, Long prixMaxCentimes, EcouteurAgence ecouteur, Annulation annulation) {
        if (panneRecherche != null) {
            throw panneRecherche;
        }
        if (barriere != null) {
            try {
                while (!barriere.await(20, TimeUnit.MILLISECONDS)) {
                    if (annulation.estAnnulee()) {
                        interrompue.set(true);
                        return;
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
        incidents.forEach(ecouteur::hotelEnEchec);
        offres.forEach(ecouteur::offre);
        ecouteur.bilan(offres.size() + incidents.size(), offres.size());
    }

    @Override
    public Offre consulter(String idOffre) {
        return offres.stream().filter(o -> o.id().equals(idOffre)).findFirst()
                .orElseThrow(() -> new EchecAgence(EchecAgence.Nature.INTROUVABLE, "aucune offre " + idOffre));
    }

    @Override
    public Photo photo(String idOffre) {
        return new Photo(new byte[]{1, 2, 3}, "image/jpeg");
    }

    @Override
    public synchronized Confirmation reserver(String cle, String idOffre, String nom, String prenom) {
        if (panneReservation != null) {
            EchecAgence e = panneReservation;
            panneReservation = null;
            throw e;
        }
        Confirmation connue = parCle.get(cle);
        if (connue != null) {
            return new Confirmation(connue.reference(), true, connue.prixCentimes(), connue.hotel(), this.nom);
        }
        Offre o = consulter(idOffre);
        Confirmation c = new Confirmation("REF-" + reservationsReelles.incrementAndGet(), false,
                o.prixCentimes(), o.hotel(), this.nom);
        parCle.put(cle, c);
        return c;
    }
}
