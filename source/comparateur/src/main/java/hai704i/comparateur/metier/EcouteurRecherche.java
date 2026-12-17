package hai704i.comparateur.metier;

import java.util.List;

/**
 * Ce que le comparateur envoie à son interface (CLI ou fenêtre). Les méthodes sont appelées UNE à la
 * fois, dans l'ordre d'arrivée, par un fil dédié : l'interface n'a rien à synchroniser, mais une fenêtre
 * Swing doit repasser par le fil graphique (SwingUtilities.invokeLater).
 */
public interface EcouteurRecherche {

    /** Une offre vient d'arriver (ordre d'arrivée, pas encore classée). */
    void offre(Offre offre);

    /** Une agence ou un hôtel n'a pas répondu. */
    void incident(Incident incident);

    /** C'est fini : le CLASSEMENT FINAL par prix, de la moins chère à la plus chère. */
    void fin(List<Offre> classement, boolean annulee);
}
