package hai704i.comparateur.metier;

/**
 * Pourquoi un appel à une agence a échoué, dans le VOCABULAIRE DU COMPARATEUR. La CLI et l'interface
 * graphique n'ont jamais à connaître un statut gRPC : la couche cliente les traduit en natures.
 */
public class EchecAgence extends RuntimeException {

    public enum Nature {
        /** L'agence (ou l'hôtel derrière elle) est injoignable. Résultat INCERTAIN pour une réservation. */
        INDISPONIBLE(true, "service injoignable"),
        /** Pas de réponse dans le délai. Résultat INCERTAIN pour une réservation. */
        TROP_LENT(true, "pas de réponse dans le délai"),
        /** Panne interne. Résultat INCERTAIN pour une réservation. */
        ERREUR(true, "erreur du service"),
        DEMANDE_INVALIDE(false, "demande invalide"),
        INTROUVABLE(false, "offre introuvable"),
        /** La chambre est déjà prise : il faut relancer une recherche. */
        CHAMBRE_PRISE(false, "chambre déjà prise"),
        NON_AUTORISEE(false, "opération non autorisée"),
        /** L'agence est mal configurée chez l'hôtel (identité refusée) : rien à faire côté comparateur. */
        AGENCE_MAL_CONFIGUREE(false, "agence non reconnue par l'hôtel");

        private final boolean incertain;
        private final String libelle;

        Nature(boolean incertain, String libelle) {
            this.incertain = incertain;
            this.libelle = libelle;
        }

        /** Vrai : on ne sait pas si l'opération a eu lieu ; pour une réservation, on peut REJOUER la même demande. */
        public boolean incertain() {
            return incertain;
        }

        public String libelle() {
            return libelle;
        }
    }

    private final Nature nature;

    public EchecAgence(Nature nature, String detail) {
        super(detail);
        this.nature = nature;
    }

    public EchecAgence(Nature nature, String detail, Throwable cause) {
        super(detail, cause);
        this.nature = nature;
    }

    public Nature nature() {
        return nature;
    }

    /** Une phrase lisible pour l'utilisateur. */
    public String libelle() {
        String detail = getMessage();
        return detail == null || detail.isBlank() ? nature.libelle() : nature.libelle() + " : " + detail;
    }
}
