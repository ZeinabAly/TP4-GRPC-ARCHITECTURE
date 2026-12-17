package hai704i.hotel.serveur.service;

import static hai704i.hotel.serveur.service.RefusMetier.Nature.DEMANDE_INVALIDE;

import hai704i.hotel.serveur.domaine.Sejour;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/**
 L'identifiant d'une offre : « P-102/2026-12-20/2026-12-23/2 »
 (chambre / arrivée / départ / personnes)
 Une offre n'est pas stockée : elle se RECALCULE à partir de l'identifiant. L'hôtel n'a donc
 aucune table d'offres à garder cohérente et un identifiant ne dit rien du prix (le prix
 dépend de l'agence qui demande)
 */
record IdOffre(String chambreId, Sejour sejour) {

    @Override
    public String toString() {
        return chambreId + "/" + sejour.arrivee() + "/" + sejour.depart() + "/" + sejour.personnes();
    }

    static IdOffre de(String chambreId, Sejour sejour) {
        return new IdOffre(chambreId, sejour);
    }

    /** Lit un identifiant ; refuse (DEMANDE_INVALIDE) tout ce qui n'a pas cette forme */
    static IdOffre lire(String texte) {
        if (texte == null || texte.isBlank()) {
            throw new RefusMetier(DEMANDE_INVALIDE, "l'identifiant d'offre est obligatoire");
        }
        String[] p = texte.split("/", -1);
        if (p.length != 4 || p[0].isBlank()) {
            throw new RefusMetier(DEMANDE_INVALIDE, "identifiant d'offre illisible : '" + texte + "'");
        }
        try {
            return new IdOffre(p[0], new Sejour(LocalDate.parse(p[1]), LocalDate.parse(p[2]), Integer.parseInt(p[3])));
        } catch (DateTimeParseException | NumberFormatException e) {
            throw new RefusMetier(DEMANDE_INVALIDE, "identifiant d'offre illisible : '" + texte + "'");
        }
    }
}
