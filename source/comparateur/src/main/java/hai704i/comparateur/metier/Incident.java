package hai704i.comparateur.metier;

/**
 * Quelqu'un n'a pas répondu à la recherche : une agence entière, ou un hôtel d'une agence.
 *
 * @param hotel null quand c'est l'agence elle-même qui est en défaut
 */
public record Incident(String agence, String hotel, Cause cause, String detail) {

    public enum Cause {
        AGENCE_INJOIGNABLE("agence injoignable"),
        AGENCE_TROP_LENTE("agence trop lente"),
        AGENCE_ERREUR("erreur de l'agence"),
        HOTEL_INJOIGNABLE("hôtel injoignable (arrêté ?)"),
        HOTEL_TROP_LENT("hôtel trop lent"),
        HOTEL_IDENTITE_REFUSEE("l'hôtel refuse l'identité de l'agence"),
        HOTEL_NON_AUTORISE("l'hôtel refuse cette opération à l'agence"),
        HOTEL_ERREUR("erreur de l'hôtel");

        private final String libelle;

        Cause(String libelle) {
            this.libelle = libelle;
        }

        public String libelle() {
            return libelle;
        }
    }

    /** Une phrase lisible : « Agence Soleil / Hotel Lent : hôtel trop lent ». */
    public String texte() {
        String qui = hotel == null ? agence : agence + " / " + hotel;
        return qui + " : " + cause.libelle() + (detail == null || detail.isBlank() ? "" : " (" + detail + ")");
    }
}
