package hai704i.hotel.serveur.domaine;

/** L'identité publique de l'hôtel : de quoi présenter ses offres. */
public record InfoHotel(String code, String nom, String pays, String ville, String rue, String numero,
                        int etoiles) {
}
