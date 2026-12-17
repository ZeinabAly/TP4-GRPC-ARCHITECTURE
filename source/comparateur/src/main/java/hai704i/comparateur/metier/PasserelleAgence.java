package hai704i.comparateur.metier;

/**
 * Ce que le métier du comparateur attend d'UNE agence. Aucune classe gRPC ici : la réalisation réseau
 * (client/ClientAgence) est seule à connaître stubs, canaux et statuts ; les tests utilisent de fausses
 * agences. Chaque méthode peut lever {@link EchecAgence}.
 */
public interface PasserelleAgence {

    String nom();

    /**
     * Cherche et passe chaque résultat à {@code ecouteur} AU FIL DE L'EAU ; rend la main quand le flux
     * est fini ou annulé. Un {@link EchecAgence} signifie que l'agence a failli (les offres déjà reçues
     * restent valables).
     */
    void rechercher(Sejour sejour, Long prixMaxCentimes, EcouteurAgence ecouteur, Annulation annulation);

    Offre consulter(String idOffre);

    Photo photo(String idOffre);

    Confirmation reserver(String cle, String idOffre, String nom, String prenom);
}
