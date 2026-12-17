package hai704i.hotel.serveur.service;

/**
 * Un refus PRÉVU par le métier (et non une panne). Chaque nature correspond à une ligne du
 * tableau « situation -> statut » ; c'est la couche gRPC qui choisit le statut
 */
public class RefusMetier extends RuntimeException {

    public enum Nature {
        /** Identité absente, inconnue ou secret faux */
        NON_AUTHENTIFIE,
        /** Agence connue, mais pas autorisée pour cette opération */
        NON_AUTORISE,
        /** Demande mal formée : dates incohérentes, personnes impossibles, identifiant illisible */
        DEMANDE_INVALIDE,
        /** L'offre n'existe pas (ou plus) */
        INTROUVABLE,
        /** La chambre existe mais est déjà prise pour ces nuits */
        CHAMBRE_PRISE,
        /** La clé d'idempotence a déjà servi pour une AUTRE demande */
        CLE_REUTILISEE
    }

    private final Nature nature;

    public RefusMetier(Nature nature, String message) {
        super(message);
        this.nature = nature;
    }

    public Nature nature() {
        return nature;
    }
}
