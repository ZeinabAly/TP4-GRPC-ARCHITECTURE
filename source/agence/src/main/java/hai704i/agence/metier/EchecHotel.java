package hai704i.agence.metier;

/**
 * Pourquoi un appel à un hôtel a échoué, dans le VOCABULAIRE DE L'AGENCE (et non en codes gRPC).
 * La couche cliente gRPC traduit chaque statut reçu en l'une de ces natures ; le métier de l'agence
 * ne voit jamais un statut.
 */
public class EchecHotel extends RuntimeException {

    public enum Nature {
        /** Hôtel arrêté ou réseau coupé (UNAVAILABLE). */
        INJOIGNABLE(true),
        /** Pas de réponse avant la deadline (DEADLINE_EXCEEDED) : on ne sait pas s'il a travaillé. */
        TROP_LENT(true),
        /** L'hôtel ne reconnaît pas notre identité (UNAUTHENTICATED) : notre configuration est fausse. */
        IDENTITE_REFUSEE(false),
        /** L'hôtel nous connaît mais nous refuse l'opération (PERMISSION_DENIED). */
        NON_AUTORISEE(false),
        /** L'hôtel juge la demande invalide (INVALID_ARGUMENT). */
        DEMANDE_REFUSEE(false),
        /** Offre ou hôtel inexistant (NOT_FOUND). */
        INTROUVABLE(false),
        /** Chambre déjà prise (ABORTED). */
        CHAMBRE_PRISE(false),
        /** Panne interne de l'hôtel (INTERNAL, UNKNOWN...). */
        ERREUR_HOTEL(true);

        private final boolean panne;

        Nature(boolean panne) {
            this.panne = panne;
        }

        /** Vrai : l'hôtel (ou le réseau) est en défaut. Faux : l'hôtel a répondu, par un refus métier. */
        public boolean estUnePanne() {
            return panne;
        }
    }

    private final Nature nature;

    public EchecHotel(Nature nature, String detail) {
        super(detail);
        this.nature = nature;
    }

    public EchecHotel(Nature nature, String detail, Throwable cause) {
        super(detail, cause);
        this.nature = nature;
    }

    public Nature nature() {
        return nature;
    }
}
