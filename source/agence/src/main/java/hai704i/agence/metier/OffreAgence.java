package hai704i.agence.metier;

/**
 * Une offre telle que l'agence la publie. {@code id} est l'identifiant COMPOSÉ
 * « code_hotel|id_hotel » : deux hôtels peuvent avoir des identifiants identiques, jamais l'agence.
 */
public record OffreAgence(String id, String codeHotel, InfoHotel hotel, OffreHotel offre) {
}
