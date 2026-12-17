package hai704i.comparateur.metier;

/** @param rejeu vrai : l'hôtel a reconnu une demande déjà traitée (aucune nouvelle réservation) */
public record Confirmation(String reference, boolean rejeu, long prixCentimes, String hotel, String agence) {
}
