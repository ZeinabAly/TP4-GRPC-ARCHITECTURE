package hai704i.agence.metier;

/** Reçoit les résultats AU FIL DE L'EAU */
public interface EcouteurRecherche {

    void offre(OffreAgence offre);

    void incident(IncidentHotel incident);
}
