package hai704i.agence.metier;

/** Ce que l'hôtel rend après une réservation. */
public record ReservationFaite(String reference, boolean rejeu, long prixSejourCentimes) {
}
