package hai704i.agence.metier;

/** Ce que l'agence rend au comparateur : la réservation de l'hôtel, plus de quoi l'identifier. */
public record ReservationAgence(String reference, boolean rejeu, long prixSejourCentimes,
                                String idOffre, String nomHotel) {
}
