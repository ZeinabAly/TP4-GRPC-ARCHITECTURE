package hai704i.hotel.serveur.domaine;

/** Une chambre libre pour un séjour, AU PRIX D'UNE AGENCE. Calculée à la demande, jamais stockée. */
public record Offre(String id, Chambre chambre, Sejour sejour, long prixNuitCentimes, long prixSejourCentimes) {
}
