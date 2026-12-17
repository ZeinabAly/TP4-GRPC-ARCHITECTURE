package hai704i.comparateur.metier;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Le métier du comparateur : la SEULE chose que connaissent la CLI et l'interface graphique. Il
 * interroge plusieurs agences en parallèle, agrège, classe par prix, et dirige chaque consultation ou
 * réservation vers l'agence qui a proposé l'offre. Aucune classe gRPC.
 */
public class Comparateur {

    private final Map<String, PasserelleAgence> agences = new LinkedHashMap<>();

    public Comparateur(List<PasserelleAgence> agences) {
        for (PasserelleAgence a : agences) {
            this.agences.put(a.nom(), a);
        }
    }

    public List<String> nomsAgences() {
        return List.copyOf(agences.keySet());
    }

    /** Lance une recherche chez toutes les agences en même temps ; rend la main aussitôt. */
    public Recherche rechercher(Sejour sejour, Long prixMaxCentimes, EcouteurRecherche ecouteur) {
        return new Recherche(List.copyOf(agences.values()), sejour, prixMaxCentimes, ecouteur);
    }

    /** Le détail d'une offre, demandé à l'agence qui l'a proposée. */
    public Offre consulter(Offre offre) {
        return agenceDe(offre).consulter(offre.id());
    }

    public Photo photo(Offre offre) {
        return agenceDe(offre).photo(offre.id());
    }

    /** Crée la demande (et sa clé de rejeu) ; ne l'envoie pas. */
    public DemandeReservation nouvelleDemande(Offre offre, String nom, String prenom) {
        return DemandeReservation.nouvelle(offre, nom, prenom);
    }

    /**
     * Envoie la demande. L'appeler UNE SECONDE FOIS avec la MÊME demande (même clé) est sûr : l'hôtel
     * rend la même réservation, et {@code rejeu} vaut vrai.
     */
    public Confirmation reserver(DemandeReservation d) {
        return agenceDe(d.offre()).reserver(d.cle(), d.offre().id(), d.nom(), d.prenom());
    }

    private PasserelleAgence agenceDe(Offre offre) {
        PasserelleAgence a = agences.get(offre.agence());
        if (a == null) {
            throw new EchecAgence(EchecAgence.Nature.INTROUVABLE, "agence inconnue : " + offre.agence());
        }
        return a;
    }
}
