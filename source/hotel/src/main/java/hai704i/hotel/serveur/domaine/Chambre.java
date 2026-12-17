package hai704i.hotel.serveur.domaine;

/**
 * Une chambre de l'hôtel.
 * Le prix de base ne sort JAMAIS de l'hôtel : ni message, ni journal, ni offre.
 */
public record Chambre(String id, String type, int lits, long prixBaseCentimes, boolean photo) {
}
