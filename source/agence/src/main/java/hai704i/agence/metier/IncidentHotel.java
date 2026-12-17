package hai704i.agence.metier;

/** Un hôtel qui n'a pas répondu : NOMMÉ, avec la cause, pour que l'appelant sache quoi en dire. */
public record IncidentHotel(String codeHotel, String nomHotel, EchecHotel.Nature cause, String detail) {
}
