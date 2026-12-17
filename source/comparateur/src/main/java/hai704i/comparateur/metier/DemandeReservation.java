package hai704i.comparateur.metier;

import java.util.UUID;

/**
 * Une demande de réservation, construite UNE fois. Sa {@code cle} (un UUID) est choisie à la création
 * et ne change plus : la rejouer envoie la MÊME clé, et l'hôtel rend la même réservation.
 */
public record DemandeReservation(Offre offre, String nom, String prenom, String cle) {

    public static DemandeReservation nouvelle(Offre offre, String nom, String prenom) {
        return new DemandeReservation(offre, nom, prenom, UUID.randomUUID().toString());
    }
}
