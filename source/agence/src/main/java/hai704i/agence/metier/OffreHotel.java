package hai704i.agence.metier;

/** Une offre vue de l'agence : l'identifiant est CELUI DE L'HÔTEL (unique dans l'hôtel seulement). */
public record OffreHotel(String idOffre, String typeChambre, int lits, Sejour sejour, int nuits,
                         long prixSejourCentimes, boolean photo) {
}
