package hai704i.hotel.serveur.domaine;

/**
 * Une réservation enregistrée.
 * La {@code cle} est la clé d'idempotence choisie par l'agence : elle est conservée avec la
 * réservation, ce qui permet de reconnaître un rejeu, même après un redémarrage de l'hôtel.
 */
public record Reservation(String reference, String chambreId, Sejour sejour, String agenceId,
                          String nom, String prenom, long prixSejourCentimes, String cle) {
}
