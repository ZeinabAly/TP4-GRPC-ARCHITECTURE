package hai704i.comparateur.metier;

/**
 * Une offre telle que le comparateur la montre.
 *
 * @param agence l'agence qui la propose (son nom) : la MÊME chambre peut venir de deux agences, à
 *               deux prix différents
 * @param id     l'identifiant COMPOSÉ « hôtel|offre » de l'agence, opaque pour le comparateur
 */
public record Offre(String agence, String id, String hotel, int etoiles, String ville, String adresse,
                    String chambre, int lits, int nuits, long prixCentimes, boolean photo) {

    public String prixTexte() {
        return Montants.euros(prixCentimes);
    }

    public String etoilesTexte() {
        return "*".repeat(Math.max(0, etoiles));
    }
}
