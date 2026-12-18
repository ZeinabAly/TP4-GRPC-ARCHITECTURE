package hai704i.agence.metier;

/**
 * Ce que le métier de l'agence attend d'UN hôtel
 */
public interface PasserelleHotel {

    /** Le code de l'hôtel chez cette agence (configuration) : préfixe des identifiants d'offre. */
    String code();

    /** Le nom de l'hôtel (configuration) : sert aussi quand l'hôtel est injoignable. */
    String nom();

    ReponseRecherche rechercher(Sejour sejour, Long prixMaxCentimes);

    ReponseConsultation consulter(String idOffreHotel);

    Photo photo(String idOffreHotel);

    ReservationFaite reserver(String cle, String idOffreHotel, String nom, String prenom);
}
