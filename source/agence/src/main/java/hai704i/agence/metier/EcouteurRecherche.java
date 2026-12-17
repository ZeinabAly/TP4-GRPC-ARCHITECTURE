package hai704i.agence.metier;

/** Reçoit les résultats AU FIL DE L'EAU. Toujours appelé par le même fil d'exécution (jamais deux à la fois). */
public interface EcouteurRecherche {

    void offre(OffreAgence offre);

    void incident(IncidentHotel incident);
}
