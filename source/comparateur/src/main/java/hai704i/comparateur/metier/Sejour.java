package hai704i.comparateur.metier;

/** Un séjour demandé : dates ISO « AAAA-MM-JJ » (dates civiles) et nombre de personnes. */
public record Sejour(String arrivee, String depart, int personnes) {
}
