package hai704i.agence.metier;

/** @param annule vrai si la recherche a été interrompue (le comparateur n'écoute plus) */
public record Bilan(int interroges, int ayantRepondu, boolean annule) {
}
