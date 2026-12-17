package hai704i.agence.metier;

/** Un séjour tel que l'agence le transmet : l'agence n'interprète pas les dates, l'hôtel est seul juge. */
public record Sejour(String arrivee, String depart, int personnes) {
}
